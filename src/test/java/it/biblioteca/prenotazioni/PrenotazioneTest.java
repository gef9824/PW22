package it.biblioteca.prenotazioni;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.prenotazioni.entity.Fascia;
import it.biblioteca.prenotazioni.entity.Prenotazione;
import it.biblioteca.prenotazioni.entity.StatoPrenotazione;

/** ST-2: transizioni di stato della prenotazione e ordine dei controlli di SD-4, senza database. */
class PrenotazioneTest {

    private static final LocalDate GIORNO = LocalDate.of(2026, 11, 3);
    private static final LocalDateTime CREATA = LocalDateTime.of(2026, 11, 1, 12, 0);

    private static Prenotazione confermata() {
        return new Prenotazione(null, null, new Fascia(GIORNO.atTime(10, 0)), CREATA);
    }

    private static void atteso(Runnable operazione, CodiceErrore codice) {
        assertThatThrownBy(operazione::run).isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                e -> assertThat(e.getCodice()).isEqualTo(codice));
    }

    @Test
    void nasceConfermataSenzaIstantiDiChiusura() {
        Prenotazione p = confermata();
        assertThat(p.getStato()).isEqualTo(StatoPrenotazione.CONFERMATA);
        assertThat(p.getAnnullataIl()).isNull();
        assertThat(p.getCheckInIl()).isNull();
        assertThat(p.getCreataIl()).isEqualTo(CREATA);
        assertThat(p.annullabile(GIORNO.atTime(8, 0, 59))).isTrue();
        assertThat(p.annullabile(GIORNO.atTime(8, 1, 0))).isFalse();
    }

    @Test
    void l_annullamentoRegistraLIstanteESoloFinoAlLimite() {
        Prenotazione p = confermata();
        p.annulla(GIORNO.atTime(8, 0, 59));
        assertThat(p.getStato()).isEqualTo(StatoPrenotazione.ANNULLATA);
        assertThat(p.getAnnullataIl()).isEqualTo(GIORNO.atTime(8, 0, 59));
        assertThat(p.annullabile(GIORNO.atTime(7, 0))).as("non piu' confermata").isFalse();

        Prenotazione tardiva = confermata();
        atteso(() -> tardiva.annulla(GIORNO.atTime(8, 1, 0)), CodiceErrore.ANNULLAMENTO_OLTRE_LIMITE);
        assertThat(tardiva.getStato()).as("lo stato non cambia").isEqualTo(StatoPrenotazione.CONFERMATA);
        assertThat(tardiva.getAnnullataIl()).isNull();
    }

    @Test
    void lo_statoSiControllaPrimaDelLimite() {
        Prenotazione p = confermata();
        p.annulla(GIORNO.atTime(7, 0));
        // gia' annullata e oltre il limite: vince NON_CONFERMATA (SD-4: stato al passo 5, limite al 6)
        atteso(() -> p.annulla(GIORNO.atTime(9, 30)), CodiceErrore.PRENOTAZIONE_NON_CONFERMATA);
    }

    @Test
    void ilCheckInValidoImpostaUtilizzataELIstante() {
        Prenotazione p = confermata();
        p.registraCheckIn(GIORNO.atTime(10, 15, 59));
        assertThat(p.getStato()).isEqualTo(StatoPrenotazione.UTILIZZATA);
        assertThat(p.getCheckInIl()).isEqualTo(GIORNO.atTime(10, 15, 59));
        atteso(() -> p.registraCheckIn(GIORNO.atTime(10, 20)), CodiceErrore.PRENOTAZIONE_NON_CONFERMATA);
        atteso(() -> p.annulla(GIORNO.atTime(7, 0)), CodiceErrore.PRENOTAZIONE_NON_CONFERMATA);
    }

    @Test
    void ilCheckInFuoriFinestraDaIDueErroriDiRb19() {
        Prenotazione presto = confermata();
        atteso(() -> presto.registraCheckIn(GIORNO.atTime(9, 59, 59)), CodiceErrore.CHECKIN_NON_ANCORA_APERTO);
        Prenotazione tardi = confermata();
        atteso(() -> tardi.registraCheckIn(GIORNO.atTime(10, 16, 0)), CodiceErrore.CHECKIN_SCADUTO);
        assertThat(presto.getStato()).isEqualTo(StatoPrenotazione.CONFERMATA);
        assertThat(tardi.getStato()).isEqualTo(StatoPrenotazione.CONFERMATA);
        assertThat(tardi.getCheckInIl()).isNull();
    }

    @Test
    void laChiusuraPerMancataPresentazioneEDaConfermataESolo() {
        Prenotazione p = confermata();
        p.chiudiPerMancataPresentazione();
        assertThat(p.getStato()).isEqualTo(StatoPrenotazione.MANCATA_PRESENTAZIONE);
        assertThat(p.getCheckInIl()).isNull();
        assertThat(p.getAnnullataIl()).isNull();
        atteso(p::chiudiPerMancataPresentazione, CodiceErrore.PRENOTAZIONE_NON_CONFERMATA);
        atteso(() -> p.registraCheckIn(GIORNO.atTime(10, 5)), CodiceErrore.PRENOTAZIONE_NON_CONFERMATA);
    }
}
