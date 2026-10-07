package it.biblioteca.prenotazioni.service;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.prenotazioni.dto.DisponibilitaGiornoDto;
import it.biblioteca.prenotazioni.dto.FasciaDisponibilitaDto;
import it.biblioteca.prenotazioni.dto.RisorsaLiberaDto;
import it.biblioteca.prenotazioni.entity.Fascia;
import it.biblioteca.prenotazioni.repository.PrenotazioneRepository;
import it.biblioteca.prenotazioni.repository.PrenotazioneRepository.OccupazioneFascia;
import it.biblioteca.prenotazioni.repository.RisorsaRepository;
import it.biblioteca.prenotazioni.repository.SpazioRepository;

/**
 * Disponibilita' degli spazi (UC-07): la «Smart Query» (Q-08) delle risorse libere. Una prenotazione confermata non
 * ancora chiusa dal job occupa la risorsa solo fino a hh:15:59 (RB-19): la disponibilita' e' quella reale anche prima
 * che il job giri. Legge l'orologio una volta per richiesta; la soglia dei 16 minuti la calcola {@link Fascia}.
 */
@Service
public class DisponibilitaService {

    private final SpazioRepository spazi;
    private final RisorsaRepository risorse;
    private final PrenotazioneRepository prenotazioni;
    private final Clock clock;

    public DisponibilitaService(SpazioRepository spazi, RisorsaRepository risorse, PrenotazioneRepository prenotazioni,
            Clock clock) {
        this.spazi = spazi;
        this.risorse = risorse;
        this.prenotazioni = prenotazioni;
        this.clock = clock;
    }

    /** EP-38: le 10 fasce del giorno con le risorse libere; di domenica {@code aperto} e' falso e l'elenco vuoto. */
    @Transactional(readOnly = true)
    public DisponibilitaGiornoDto fasce(Integer spazioId, LocalDate data) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Byte id = SpazioService.idSpazio(spazioId);
        if (id == null || !spazi.existsById(id)) {
            throw new RisorsaNonTrovataException(CodiceErrore.SPAZIO_NON_TROVATO);
        }
        if (data.getDayOfWeek() == DayOfWeek.SUNDAY) {
            return new DisponibilitaGiornoDto(data, false, List.of());
        }
        long attive = risorse.countBySpazioIdAndAttivaTrue(id);
        Map<LocalDateTime, Long> occupate = new HashMap<>();
        for (OccupazioneFascia o : prenotazioni.occupatePerFascia(id, data.atStartOfDay(), data.plusDays(1).atStartOfDay(),
                Fascia.limiteOccupazione(ora))) {
            occupate.put(o.getInizio(), o.getOccupate());
        }
        List<FasciaDisponibilitaDto> fasce = Fascia.delGiorno(data).stream()
                .map(f -> new FasciaDisponibilitaDto(f.inizio(), attive - occupate.getOrDefault(f.inizio(), 0L),
                        f.nellaFinestra(ora)))
                .toList();
        return new DisponibilitaGiornoDto(data, true, fasce);
    }

    /** EP-39: risorse attive libere nella fascia, per codice. 404 spazio, poi 409 {@code FASCIA_NON_VALIDA}. */
    @Transactional(readOnly = true)
    public List<RisorsaLiberaDto> risorseLibere(Integer spazioId, LocalDateTime inizioFascia) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Byte id = SpazioService.idSpazio(spazioId);
        if (id == null || !spazi.existsById(id)) {
            throw new RisorsaNonTrovataException(CodiceErrore.SPAZIO_NON_TROVATO);
        }
        Fascia fascia = Fascia.di(inizioFascia);
        return risorse.liberePerFascia(id, fascia.inizio(), Fascia.limiteOccupazione(ora)).stream()
                .map(RisorsaLiberaDto::da).toList();
    }
}
