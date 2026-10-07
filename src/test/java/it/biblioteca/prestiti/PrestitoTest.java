package it.biblioteca.prestiti;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.prestiti.entity.Prestito;

/**
 * RB-09 e RB-11: scadenza, ritardo e restituzione con i casi limite, senza database. Il blocco di RB-10 (ritardo oltre
 * 15 giorni) non è nel dominio: lo calcola la query di {@code UtenteService.bloccatoPerRitardo}, provata in
 * {@code ServiziTesseramentoTest} e {@code PrestitiHttpTest}.
 */
class PrestitoTest {

    private static final LocalDate INIZIO = LocalDate.of(2026, 9, 1);

    private static Prestito prestito() {
        return new Prestito(null, null, INIZIO);
    }

    @Test
    void laScadenzaEAi30GiorniDallInizio() {
        assertThat(prestito().scadenza()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(new Prestito(null, null, LocalDate.of(2026, 1, 31)).scadenza()).isEqualTo(LocalDate.of(2026, 3, 2));
        assertThat(new Prestito(null, null, LocalDate.of(2024, 2, 1)).scadenza()).as("anno bisestile").isEqualTo(LocalDate.of(2024, 3, 2));
    }

    @Test
    void ilGiornoDellaScadenzaNonEAncoraRitardoDalGiornoDopoSi() {
        Prestito p = prestito();
        LocalDate scadenza = p.scadenza();
        assertThat(p.inRitardo(INIZIO.plusDays(29))).as("giorno 29").isFalse();
        assertThat(p.inRitardo(INIZIO.plusDays(30))).as("giorno 30: l'ultimo giorno utile").isFalse();
        assertThat(p.giorniDiRitardo(scadenza)).isZero();
        assertThat(p.inRitardo(INIZIO.plusDays(31))).as("giorno 31: primo giorno di ritardo").isTrue();
        assertThat(p.giorniDiRitardo(scadenza.plusDays(1))).isEqualTo(1);
        assertThat(p.giorniDiRitardo(scadenza.plusDays(20))).isEqualTo(20);
    }

    @Test
    void unPrestitoChiusoNonEInRitardo() {
        Prestito p = prestito();
        LocalDate molto = p.scadenza().plusDays(40);
        p.chiudi(molto);
        assertThat(p.aperto()).isFalse();
        assertThat(p.inRitardo(molto)).isFalse();
        assertThat(p.giorniDiRitardo(molto)).isZero();
        assertThat(p.getDataRestituzione()).isEqualTo(molto);
    }

    @Test
    void laRestituzioneEConsentitaAncheInRitardoMaNonSiRipete() {
        Prestito p = prestito();
        p.chiudi(INIZIO.plusDays(500)); // molto in ritardo: nessun controllo (RB-11)
        assertThatThrownBy(() -> p.chiudi(INIZIO.plusDays(501))).isInstanceOfSatisfying(
                RegolaDiBusinessViolataException.class,
                e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.NESSUN_PRESTITO_APERTO));
        assertThat(p.getDataRestituzione()).as("la prima data resta").isEqualTo(INIZIO.plusDays(500));
    }
}
