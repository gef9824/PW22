package it.biblioteca.tesseramento.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;

/** Regole di RB-01, RB-04 e del rinnovo (C-07, API-17, V-10) senza database. */
class TesseraTest {

    private static final LocalDateTime CREATA = LocalDateTime.of(2026, 1, 1, 9, 0);

    private static Tessera attivaIl(LocalDate giorno) {
        Tessera t = new Tessera(null, CREATA);
        t.attiva(giorno);
        return t;
    }

    @Test
    void unaTesseraNuovaEInAttesaESenzaDate() {
        Tessera t = new Tessera(null, CREATA);
        assertThat(t.getStato()).isEqualTo(StatoTessera.IN_ATTESA);
        assertThat(t.getDataPrimaAttivazione()).isNull();
        assertThat(t.scadenza()).isNull();
        assertThat(t.situazione(LocalDate.of(2026, 10, 6))).isEqualTo(SituazioneTessera.IN_ATTESA);
        assertThat(t.valida(LocalDate.of(2026, 10, 6))).isFalse();
    }

    @Test
    void l_attivazioneImpostaLeDateEDura12MesiConUltimoGiornoIncluso() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 20));
        assertThat(t.getStato()).isEqualTo(StatoTessera.ATTIVA);
        assertThat(t.getDataPrimaAttivazione()).isEqualTo(LocalDate.of(2026, 3, 20));
        assertThat(t.getDataInizioValidita()).isEqualTo(LocalDate.of(2026, 3, 20));
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2027, 3, 20));

        assertThat(t.valida(LocalDate.of(2027, 3, 19))).isTrue();
        assertThat(t.valida(LocalDate.of(2027, 3, 20))).as("giorno della scadenza: ancora valida").isTrue();
        assertThat(t.valida(LocalDate.of(2027, 3, 21))).as("giorno dopo: scaduta").isFalse();
        assertThat(t.scaduta(LocalDate.of(2027, 3, 21))).isTrue();
        assertThat(t.situazione(LocalDate.of(2027, 3, 20))).isEqualTo(SituazioneTessera.VALIDA);
        assertThat(t.situazione(LocalDate.of(2027, 3, 21))).isEqualTo(SituazioneTessera.SCADUTA);
    }

    @Test
    void attivazioneDiUnaTesseraGiaAttivaDa409() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 20));
        assertThatThrownBy(() -> t.attiva(LocalDate.of(2026, 4, 1)))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.TESSERA_GIA_ATTIVA));
        assertThat(t.getDataInizioValidita()).as("invariata").isEqualTo(LocalDate.of(2026, 3, 20));
    }

    @Test
    void rinnovoDiUnaTesseraScadutaParteDaOggi() {
        Tessera t = attivaIl(LocalDate.of(2025, 1, 10)); // scade il 10/01/2026
        LocalDate oggi = LocalDate.of(2026, 10, 6);
        assertThat(t.scaduta(oggi)).isTrue();

        t.rinnova(oggi);

        assertThat(t.getDataInizioValidita()).isEqualTo(oggi);
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2027, 10, 6));
        assertThat(t.getDataPrimaAttivazione()).as("la prima attivazione non cambia").isEqualTo(LocalDate.of(2025, 1, 10));
    }

    @Test
    void rinnovoDiUnaTesseraValidaSommaIGiorniResidui() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 10)); // scade il 10/03/2027
        t.rinnova(LocalDate.of(2027, 2, 20));            // esempio di C-07
        assertThat(t.getDataInizioValidita()).isEqualTo(LocalDate.of(2027, 3, 10));
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2028, 3, 10));
    }

    @Test
    void rinnovoNelGiornoDellaScadenzaEQuindiDaOggiOScadenza() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 10));
        t.rinnova(LocalDate.of(2027, 3, 10)); // ultimo giorno incluso: la tessera e' ancora valida
        assertThat(t.getDataInizioValidita()).isEqualTo(LocalDate.of(2027, 3, 10));
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2028, 3, 10));
    }

    @Test
    void rinnovoNelGiornoDopoLaScadenzaParteDaOggi() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 10));
        t.rinnova(LocalDate.of(2027, 3, 11));
        assertThat(t.getDataInizioValidita()).isEqualTo(LocalDate.of(2027, 3, 11));
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2028, 3, 11));
    }

    @Test
    void dueRinnoviConsecutiviDanno24MesiSenzaTetto() {
        Tessera t = attivaIl(LocalDate.of(2026, 3, 10));
        t.rinnova(LocalDate.of(2026, 4, 1));
        t.rinnova(LocalDate.of(2026, 4, 2));
        assertThat(t.scadenza()).isEqualTo(LocalDate.of(2029, 3, 10));
    }

    @Test
    void rinnovoDiUnaTesseraInAttesaDa409() {
        Tessera t = new Tessera(null, CREATA);
        assertThatThrownBy(() -> t.rinnova(LocalDate.of(2026, 10, 6)))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.RINNOVO_NON_CONSENTITO));
        assertThat(t.getStato()).isEqualTo(StatoTessera.IN_ATTESA);
    }

    @Test
    void ilPeriodoDiUnAnnoBisestileSiChiudeIl28Febbraio() {
        assertThat(attivaIl(LocalDate.of(2024, 2, 29)).scadenza()).isEqualTo(LocalDate.of(2025, 2, 28));
    }
}
