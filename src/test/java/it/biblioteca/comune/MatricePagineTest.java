package it.biblioteca.comune;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Chi puo' aprire ciascuna pagina (2.5 §2.5.3, G-04, V-21): ogni percorso per i cinque attori. Esiti: 200 la pagina,
 * 302 il reindirizzamento (all'accesso per chi non ha fatto l'accesso, alla pagina iniziale per chi non deve vedere
 * S-02), 403 la pagina «Non hai i permessi». I percorsi si controllano anche contro la tabella di 2.5.
 * Si aggiungono le righe di ogni blocco di schermate man mano che le pagine esistono.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class MatricePagineTest {

    enum Attore { VISITATORE, UTENTE, OPERATORE, BIBLIOTECARIO, AMMINISTRATORE }

    /** Una pagina: sigla, percorso da chiedere e gli esiti nell'ordine di {@link Attore}. */
    record Pagina(String id, String percorso, String... esiti) {
    }

    private static final String T = "200";
    private static final String R = "302";
    private static final String N = "403";

    static final List<Pagina> PAGINE = List.of(
            new Pagina("S-01", "/accesso", T, T, T, T, T),
            new Pagina("S-02", "/preiscrizione", T, R, R, R, R),
            new Pagina("S-03", "/catalogo", T, T, T, T, T),
            new Pagina("S-04", "/catalogo/1", T, T, T, T, T),
            new Pagina("S-05", "/spazi", T, T, T, T, T),
            new Pagina("S-06", "/me/prenotazioni", R, T, N, N, N),
            new Pagina("S-07", "/me/prestiti", R, T, N, N, N),
            new Pagina("S-08", "/me/profilo", R, T, N, N, N),
            new Pagina("S-09", "/prestiti/registra", R, N, T, T, N),
            new Pagina("S-10", "/prestiti", R, N, T, T, N),
            new Pagina("S-11", "/prenotazioni/check-in", R, N, T, T, N),
            new Pagina("S-12", "/utenti", R, N, T, T, N),
            new Pagina("S-13", "/utenti/nuovo", R, N, T, T, N),
            new Pagina("S-14", "/titoli/gestione", R, N, N, T, N),
            new Pagina("S-15", "/spazi/gestione", R, N, N, N, T),
            new Pagina("S-16", "/personale", R, N, N, N, T),
            new Pagina("S-17", "/dashboard", R, N, N, N, T),
            new Pagina("S-18", "/password", R, T, T, T, T));

    private static final Map<Attore, String> ACCOUNT = new EnumMap<>(Map.of(
            Attore.UTENTE, "giulia.ferrari@utenti.example",
            Attore.OPERATORE, "gloria.marino@biblioteca.example",
            Attore.BIBLIOTECARIO, "bruno.santoro@biblioteca.example",
            Attore.AMMINISTRATORE, "anna.moretti@biblioteca.example"));

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
    }

    @TestFactory
    Stream<DynamicTest> chiPuoAprireOgniPagina() throws Exception {
        Map<Attore, ClienteHttp> sessioni = new EnumMap<>(Attore.class);
        sessioni.put(Attore.VISITATORE, new ClienteHttp(mvc));
        for (var e : ACCOUNT.entrySet()) {
            ClienteHttp b = new ClienteHttp(mvc);
            assertThat(b.accedi(e.getValue(), "PasswordDemo1").getResponse().getStatus()).isEqualTo(200);
            sessioni.put(e.getKey(), b);
        }
        List<DynamicTest> casi = new ArrayList<>();
        for (Pagina p : PAGINE) {
            for (Attore a : Attore.values()) {
                String atteso = p.esiti()[a.ordinal()];
                casi.add(DynamicTest.dynamicTest(p.id() + " " + p.percorso() + " · " + a + " → " + atteso, () -> {
                    MvcResult r = sessioni.get(a).get(p.percorso());
                    assertThat(String.valueOf(r.getResponse().getStatus())).as("%s %s", p.id(), a).isEqualTo(atteso);
                    if (atteso.equals(T)) {
                        assertThat(r.getResponse().getContentAsString()).contains("<h1").contains("skip-link").contains("lang=\"it\"");
                    }
                    if (atteso.equals(R) && a == Attore.VISITATORE) {
                        assertThat(r.getResponse().getHeader("Location")).contains("/accesso");
                    }
                }));
            }
        }
        return casi.stream();
    }

    @Test
    void ognipercorsoCoincideConLaTabellaDi2_5() throws Exception {
        String doc = Files.readString(Path.of("docs/01-analisi/Fase_2/2.5_Mockup.md"), StandardCharsets.UTF_8);
        for (Pagina p : PAGINE) {
            String generico = p.percorso().replaceAll("/catalogo/\\d+", "/catalogo/{id}");
            assertThat(doc).as("%s: riga della tabella 2.5.3", p.id())
                    .containsPattern("\\| " + p.id() + " \\| [^|]+ \\| `" + java.util.regex.Pattern.quote(generico) + "` \\|");
        }
    }

    @Test
    void unPercorsoNonNumericoDelCatalogoNonEsiste() throws Exception {
        assertThat(new ClienteHttp(mvc).get("/catalogo/abc").getResponse().getStatus()).isEqualTo(404);
    }
}
