package it.biblioteca.prenotazioni;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.prenotazioni.entity.Fascia;

/**
 * Le regole di fascia (RB-13, RB-14, RB-17, RB-19) senza database e senza orologio: ogni confronto riceve l'istante.
 * Giorni usati: lunedì 2026-11-02 … domenica 2026-11-08.
 */
class FasciaTest {

    private static final LocalDate LUNEDI = LocalDate.of(2026, 11, 2);
    private static final LocalDate DOMENICA = LocalDate.of(2026, 11, 8);
    private static final Fascia DIECI = new Fascia(LUNEDI.atTime(10, 0));

    private static void rifiuta(LocalDateTime inizio) {
        assertThatThrownBy(() -> Fascia.di(inizio)).isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                e -> assertThat(e.getCodice()).as(inizio.toString()).isEqualTo(CodiceErrore.FASCIA_NON_VALIDA));
    }

    // ------------------------------------------------------------------ RB-13

    @Test
    @DisplayName("Sono valide le dieci ore piene dalle 9 alle 18, dal lunedì al sabato")
    void valideLeDieciOrePieneDaLunediASabato() {
        for (int giorno = 0; giorno < 6; giorno++) {
            LocalDate d = LUNEDI.plusDays(giorno);
            assertThat(Fascia.delGiorno(d)).hasSize(10);
            for (int ora = 9; ora <= 18; ora++) {
                assertThat(Fascia.valida(d.atTime(ora, 0))).as("%s %d:00", d, ora).isTrue();
            }
        }
    }

    @Test
    void ilCasoLimiteDelleDiciannoveENonValidoLaDomenicaNeppure() {
        rifiuta(LUNEDI.atTime(19, 0));                 // l'ultima fascia comincia alle 18:00
        rifiuta(LUNEDI.atTime(8, 0));
        rifiuta(LUNEDI.atTime(8, 59, 59));
        rifiuta(DOMENICA.atTime(10, 0));
        rifiuta(LUNEDI.atTime(10, 30));
        rifiuta(LUNEDI.atTime(10, 0, 1));
        rifiuta(LUNEDI.atTime(10, 0, 0, 1));
        assertThat(Fascia.delGiorno(DOMENICA)).isEmpty();
        assertThatThrownBy(() -> Fascia.di(null)).isInstanceOf(RegolaDiBusinessViolataException.class);
        assertThat(Fascia.di(LUNEDI.atTime(9, 0)).inizio()).isEqualTo(LUNEDI.atTime(9, 0));
        assertThat(Fascia.di(LUNEDI.atTime(18, 0)).fine()).isEqualTo(LUNEDI.atTime(19, 0));
    }

    // ------------------------------------------------------------------ RB-14

    @Test
    void unaFasciaEIniziataDalSuoPrimoSecondo() {
        assertThat(DIECI.iniziata(LUNEDI.atTime(9, 59, 59))).as("un secondo prima: non iniziata").isFalse();
        assertThat(DIECI.iniziata(LUNEDI.atTime(10, 0, 0))).as("hh:00:00: iniziata").isTrue();
        assertThat(DIECI.iniziata(LUNEDI.atTime(10, 0, 1))).isTrue();
        assertThat(DIECI.nellaFinestra(LUNEDI.atTime(9, 59, 59))).isTrue();
        assertThat(DIECI.nellaFinestra(LUNEDI.atTime(10, 0, 0))).isFalse();
    }

    @Test
    void siPrenotaFinoAlSettimoGiornoSuccessivoNonOltre() {
        LocalDate oggi = LUNEDI;
        assertThat(new Fascia(oggi.plusDays(7).atTime(10, 0)).oltreFinestra(oggi)).as("giorno 7").isFalse();
        assertThat(new Fascia(oggi.plusDays(8).atTime(10, 0)).oltreFinestra(oggi)).as("giorno 8").isTrue();
        assertThat(new Fascia(oggi.plusDays(7).atTime(18, 0)).nellaFinestra(oggi.atTime(8, 0))).isTrue();
        assertThat(new Fascia(oggi.plusDays(8).atTime(9, 0)).nellaFinestra(oggi.atTime(8, 0))).isFalse();
        assertThat(DIECI.oltreFinestra(oggi)).isFalse();
    }

    // ------------------------------------------------------------------ RB-19

    @Test
    void ilCheckInVaDaHhZeroZeroAHhQuindiciCinquantanove() {
        assertThat(DIECI.checkInValido(LUNEDI.atTime(9, 59, 59))).as("un secondo prima dell'inizio").isFalse();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 0, 0))).as("hh:00:00").isTrue();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 15, 0))).as("minuto 15").isTrue();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 15, 59))).as("hh:15:59").isTrue();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 15, 59, 999_999_999))).isTrue();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 16, 0))).as("hh:16:00: mancata presentazione").isFalse();
        assertThat(DIECI.checkInValido(LUNEDI.atTime(10, 16, 1))).isFalse();
        assertThat(DIECI.limiteCheckIn()).isEqualTo(LUNEDI.atTime(10, 16));
    }

    @Test
    void unaConfermataOccupaLaRisorsaFinoAHhQuindiciCinquantanove() {
        // Fascia.limiteOccupazione(ora) = ora - 16 minuti: una confermata occupa se la sua fascia comincia dopo il limite
        assertThat(DIECI.inizio().isAfter(Fascia.limiteOccupazione(LUNEDI.atTime(10, 15, 59)))).isTrue();
        assertThat(DIECI.inizio().isAfter(Fascia.limiteOccupazione(LUNEDI.atTime(10, 16, 0)))).isFalse();
    }

    // ------------------------------------------------------------------ RB-17

    @Test
    void l_annullamentoEAmmessoFinoAlle0800e59PerLeDieci() {
        assertThat(DIECI.annullabile(LUNEDI.atTime(7, 59, 0))).as("2h01 prima").isTrue();
        assertThat(DIECI.annullabile(LUNEDI.atTime(8, 0, 0))).as("2h00 prima").isTrue();
        assertThat(DIECI.annullabile(LUNEDI.atTime(8, 0, 59))).as("08:00:59: l'ultimo istante accettato").isTrue();
        assertThat(DIECI.annullabile(LUNEDI.atTime(8, 1, 0))).as("1h59 prima: rifiutato").isFalse();
        assertThat(DIECI.annullabile(LUNEDI.atTime(9, 59, 0))).isFalse();
        assertThat(DIECI.annullabile(LUNEDI.atTime(10, 30, 0))).isFalse();
        assertThat(DIECI.limiteAnnullamento()).as("primo istante rifiutato").isEqualTo(LUNEDI.atTime(8, 1, 0));
        // il giorno prima è sempre ammesso
        assertThat(DIECI.annullabile(LUNEDI.minusDays(1).atTime(23, 59, 59))).isTrue();
    }

    @Test
    void leFasceDelGiornoSonoInOrdine() {
        List<LocalDateTime> inizi = Fascia.delGiorno(LUNEDI).stream().map(Fascia::inizio).toList();
        assertThat(inizi).isSorted().first().isEqualTo(LUNEDI.atTime(9, 0));
        assertThat(inizi.get(9)).isEqualTo(LUNEDI.atTime(18, 0));
    }
}
