package it.biblioteca.comune.exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class CodiceErroreTest {

    @Test
    void sonoQuarantasetteConLaRipartizioneDi2_4PiuLErroreInterno() {
        Map<HttpStatus, Long> perStato = Arrays.stream(CodiceErrore.values())
                .collect(Collectors.groupingBy(CodiceErrore::stato, Collectors.counting()));
        assertThat(CodiceErrore.values()).hasSize(47);
        assertThat(perStato).containsEntry(HttpStatus.BAD_REQUEST, 1L)
                .containsEntry(HttpStatus.UNAUTHORIZED, 2L)
                .containsEntry(HttpStatus.FORBIDDEN, 3L)
                .containsEntry(HttpStatus.NOT_FOUND, 9L)
                .containsEntry(HttpStatus.CONFLICT, 31L)
                .containsEntry(HttpStatus.INTERNAL_SERVER_ERROR, 1L);
    }

    @Test
    void ognunoHaUnMessaggioInItaliano() {
        for (CodiceErrore codice : CodiceErrore.values()) {
            assertThat(codice.messaggioPredefinito()).as(codice.name()).isNotBlank().endsWith(".");
        }
    }

    @Test
    void leEccezioniAccettanoSoloLoStatoGiusto() {
        assertThat(new RegolaDiBusinessViolataException(CodiceErrore.COPIA_RITIRATA).getCodice())
                .isEqualTo(CodiceErrore.COPIA_RITIRATA);
        assertThat(new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO).getCodice())
                .isEqualTo(CodiceErrore.UTENTE_NON_TROVATO);
        assertThatThrownBy(() -> new RegolaDiBusinessViolataException(CodiceErrore.UTENTE_NON_TROVATO))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RisorsaNonTrovataException(CodiceErrore.COPIA_RITIRATA))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
