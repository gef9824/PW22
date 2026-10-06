package it.biblioteca.comune;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import it.biblioteca.comune.dto.ErroreDto;
import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.test.DatabaseDiTest;
import tools.jackson.databind.json.JsonMapper;

/**
 * V-15 e V-16 con il {@code JsonMapper} vero dell'applicazione (Jackson 3): date {@code AAAA-MM-GG}, istanti
 * {@code AAAA-MM-GGThh:mm:ss} senza frazioni, {@code Pagina<T>} con le sole cinque chiavi di API-06.
 */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class FormatoJsonTest {

    record Esempio(LocalDate giorno, LocalDateTime istante, Integer anno) {
    }

    @Autowired
    private JsonMapper mapper;

    @Test
    void leDateSonoAaaaMmGg() {
        assertThat(mapper.writeValueAsString(new Esempio(LocalDate.of(2026, 3, 5), null, 1957)))
                .contains("\"giorno\":\"2026-03-05\"").contains("\"anno\":1957");
    }

    @Test
    void gliIstantiSonoAaaaMmGgThhMmSsSenzaFrazioniNeFuso() {
        String zeroSecondi = mapper.writeValueAsString(new Esempio(null, LocalDateTime.of(2026, 10, 6, 10, 0), null));
        assertThat(zeroSecondi).contains("\"istante\":\"2026-10-06T10:00:00\"");
        String conFrazioni = mapper.writeValueAsString(
                new Esempio(null, LocalDateTime.of(2026, 10, 6, 18, 35, 56, 318_644_000), null));
        assertThat(conFrazioni).contains("\"istante\":\"2026-10-06T18:35:56\"").doesNotContain(".318");
        assertThat(zeroSecondi).doesNotContain("Z\"").doesNotContain("+0");
    }

    @Test
    void gliIstantiDelCorpoDellaRichiestaSiLeggonoNelloStessoFormato() {
        Esempio letto = mapper.readValue("{\"giorno\":\"2026-10-06\",\"istante\":\"2026-10-06T09:00:00\"}", Esempio.class);
        assertThat(letto.giorno()).isEqualTo(LocalDate.of(2026, 10, 6));
        assertThat(letto.istante()).isEqualTo(LocalDateTime.of(2026, 10, 6, 9, 0));
    }

    @Test
    void ilCorpoDegliErroriHaLIstanteInFormatoDelleApi() {
        ErroreDto errore = new ErroreDto("X", "m", LocalDateTime.of(2026, 10, 6, 18, 35, 56, 318_644_000), "/p", null);
        assertThat(mapper.writeValueAsString(errore)).contains("\"istante\":\"2026-10-06T18:35:56\"");
    }

    @Test
    void laPaginaHaSoloLeCinqueChiaviDiApi06() {
        String json = mapper.writeValueAsString(new Pagina<>(List.of("a", "b"), 0, 20, 2, 1));
        assertThat(json).isEqualTo("{\"contenuto\":[\"a\",\"b\"],\"pagina\":0,\"dimensione\":20,"
                + "\"totaleElementi\":2,\"totalePagine\":1}");
        assertThat(json).doesNotContain("pageable").doesNotContain("\"content\"").doesNotContain("sort")
                .doesNotContain("first");
    }
}
