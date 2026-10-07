package it.biblioteca.reportistica.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.exception.RichiestaNonValidaException;
import it.biblioteca.reportistica.dto.ReportDto.MancataPresentazione;
import it.biblioteca.reportistica.dto.ReportDto.NuoveDelMese;
import it.biblioteca.reportistica.dto.ReportDto.NuoveIscrizioni;
import it.biblioteca.reportistica.dto.ReportDto.Occupazione;
import it.biblioteca.reportistica.dto.ReportDto.OccupazioneDelTipo;
import it.biblioteca.reportistica.dto.ReportDto.PrestitiDelMese;
import it.biblioteca.reportistica.dto.ReportDto.PrestitiInRitardo;
import it.biblioteca.reportistica.dto.ReportDto.PrestitiPerMese;
import it.biblioteca.reportistica.dto.ReportDto.TitoliPiuPrestati;
import it.biblioteca.reportistica.dto.ReportDto.UtentiAttivi;
import it.biblioteca.reportistica.repository.ReportRepository;

/**
 * I sette KPI del cruscotto (UC-20, §1.8). Sola lettura. Il periodo predefinito sono i dodici mesi che finiscono oggi
 * (data del {@code Clock}); {@code da} non puo' seguire {@code a} e l'intervallo non supera 5 anni (2.4, §2.4.2).
 * Il calendario delle fasce del KPI 4 si calcola qui e non con la CTE ricorsiva di 2.2 (§2.2.7): 5 anni sono oltre
 * 1.800 giorni e il limite predefinito di ricorsione di MySQL e' 1.000 passi.
 */
@Service
@Transactional(readOnly = true)
public class ReportService {

    /** Intervallo massimo ammesso fra {@code da} e {@code a}, in anni. */
    public static final int ANNI_MASSIMI = 5;
    /** Numero di titoli della classifica del KPI 6. */
    public static final int TITOLI_IN_CLASSIFICA = 10;
    /** Fasce orarie al giorno: dalle 9:00 alle 18:00 compresa, di un'ora (RB-13). */
    private static final int ORA_PRIMA_FASCIA = 9;
    private static final int ORA_ULTIMA_FASCIA = 18;

    private final ReportRepository repository;
    private final Clock clock;

    public ReportService(ReportRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** Periodo dei filtri: {@code da} e {@code a} facoltativi; se manca uno dei due si ricava dall'altro (12 mesi). */
    record Periodo(LocalDate da, LocalDate a) {
    }

    Periodo periodo(LocalDate da, LocalDate a) {
        LocalDate fine = a != null ? a : oggi();
        LocalDate inizio = da != null ? da : fine.minusMonths(12);
        if (inizio.isAfter(fine)) {
            throw new RichiestaNonValidaException("a", "La data finale non può precedere quella iniziale.");
        }
        if (fine.isAfter(inizio.plusYears(ANNI_MASSIMI))) {
            throw new RichiestaNonValidaException("a", "Il periodo non può superare " + ANNI_MASSIMI + " anni.");
        }
        return new Periodo(inizio, fine);
    }

    private LocalDate oggi() {
        return LocalDate.now(clock);
    }

    /** EP-51: sempre gli ultimi 12 mesi. */
    public UtentiAttivi utentiAttivi() {
        LocalDate a = oggi();
        LocalDate da = a.minusMonths(12);
        return new UtentiAttivi(da, a, repository.utentiAttivi(da, a));
    }

    /** EP-52. */
    public PrestitiPerMese prestitiPerMese(LocalDate da, LocalDate a) {
        Periodo p = periodo(da, a);
        Map<String, Long> conteggi = repository.prestitiPerMese(p.da(), p.a());
        List<PrestitiDelMese> mesi = new ArrayList<>();
        for (YearMonth m = YearMonth.from(p.da()); !m.isAfter(YearMonth.from(p.a())); m = m.plusMonths(1)) {
            mesi.add(new PrestitiDelMese(m.toString(), conteggi.getOrDefault(m.toString(), 0L)));
        }
        return new PrestitiPerMese(p.da(), p.a(), mesi);
    }

    /** EP-53: situazione alla data di oggi. */
    public PrestitiInRitardo prestitiInRitardo() {
        LocalDate oggi = oggi();
        long[] c = repository.prestitiAperti(oggi);
        return new PrestitiInRitardo(oggi, c[0], c[1], percentuale(c[0], c[1]));
    }

    /** EP-54: fasce utilizzate su fasce disponibili, solo fasce gia' concluse. */
    public Occupazione occupazione(LocalDate da, LocalDate a) {
        Periodo p = periodo(da, a);
        LocalDateTime ora = LocalDateTime.now(clock);
        long fasceConcluse = fasceConcluse(p.da(), p.a(), ora);
        Map<String, Long> risorse = repository.risorseAttivePerTipo();
        Map<String, Long> usate = repository.fasceUtilizzatePerTipo(p.da(), p.a(), ora.minusHours(1));
        List<OccupazioneDelTipo> tipi = new ArrayList<>();
        risorse.forEach((tipo, attive) -> {
            long disponibili = attive * fasceConcluse;
            long utilizzate = usate.getOrDefault(tipo, 0L);
            tipi.add(new OccupazioneDelTipo(tipo, utilizzate, disponibili, percentuale(utilizzate, disponibili)));
        });
        return new Occupazione(p.da(), p.a(), tipi);
    }

    /** Fasce di una risorsa nel periodo che sono gia' finite all'istante {@code ora}: 10 al giorno, dal lunedi' al sabato. */
    static long fasceConcluse(LocalDate da, LocalDate a, LocalDateTime ora) {
        long n = 0;
        for (LocalDate giorno = da; !giorno.isAfter(a) && !giorno.atStartOfDay().isAfter(ora); giorno = giorno.plusDays(1)) {
            if (giorno.getDayOfWeek() == DayOfWeek.SUNDAY) {
                continue;
            }
            for (int h = ORA_PRIMA_FASCIA; h <= ORA_ULTIMA_FASCIA; h++) {
                if (!giorno.atTime(h + 1, 0).isAfter(ora)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** EP-55. */
    public MancataPresentazione mancataPresentazione(LocalDate da, LocalDate a) {
        Periodo p = periodo(da, a);
        long[] c = repository.prenotazioniConcluse(p.da(), p.a());
        return new MancataPresentazione(p.da(), p.a(), c[0], c[1], percentuale(c[0], c[0] + c[1]));
    }

    /** EP-56. */
    public TitoliPiuPrestati titoliPiuPrestati(LocalDate da, LocalDate a) {
        Periodo p = periodo(da, a);
        return new TitoliPiuPrestati(p.da(), p.a(), repository.titoliPiuPrestati(p.da(), p.a(), TITOLI_IN_CLASSIFICA));
    }

    /** EP-57. */
    public NuoveIscrizioni nuoveIscrizioni(LocalDate da, LocalDate a) {
        Periodo p = periodo(da, a);
        Map<String, Long> conteggi = repository.nuoveIscrizioniPerMese(p.da(), p.a());
        List<NuoveDelMese> mesi = new ArrayList<>();
        for (YearMonth m = YearMonth.from(p.da()); !m.isAfter(YearMonth.from(p.a())); m = m.plusMonths(1)) {
            mesi.add(new NuoveDelMese(m.toString(), conteggi.getOrDefault(m.toString(), 0L)));
        }
        return new NuoveIscrizioni(p.da(), p.a(), mesi);
    }

    /** Percentuale con una cifra decimale (mezzo verso l'alto); {@code null} se il denominatore e' zero. */
    static Double percentuale(long parte, long totale) {
        if (totale == 0) {
            return null;
        }
        return BigDecimal.valueOf(parte).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(totale), 1, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
