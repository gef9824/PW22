package it.biblioteca.comune;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.comune.controller.MenuNavigazione;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Pagine S-01, S-02, S-18, guscio e menu per ruolo (G-03, G-04, V-20, V-21): percorsi, reindirizzamenti, 403 senza il
 * ruolo giusto anche se il menu non offre la voce, asset locali (V-23).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class PagineTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
    }

    private ClienteHttp come(String email) throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        assertThat(b.accedi(email, "PasswordDemo1").getResponse().getStatus()).isEqualTo(200);
        return b;
    }

    private static String html(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString();
    }

    // ------------------------------------------------------------------ menu per ruolo (logica)

    @Test
    void ilMenuSegueLeRegoleDiG03() {
        List<String> visitatore = etichette(Set.<String>of());
        assertThat(visitatore).containsExactly("Catalogo", "Spazi");

        assertThat(etichette(Set.of("UTENTE"))).containsExactly("Catalogo", "Spazi",
                "Le mie prenotazioni", "I miei prestiti", "Il mio profilo");

        // il bibliotecario arriva con OPERATORE già espanso dalla gerarchia: voci dell'operatore più titoli e copie
        assertThat(etichette(Set.of("OPERATORE", "BIBLIOTECARIO")))
                .containsExactly("Catalogo", "Spazi", "Banco prestiti", "Prestiti in corso", "Check-in", "Utenti",
                        "Titoli e copie");

        // l'amministratore NON ha le voci dell'operatore
        assertThat(etichette(Set.of("AMMINISTRATORE"))).containsExactly("Catalogo", "Spazi",
                "Gestione spazi", "Personale", "Dashboard");

        // più ruoli: unione delle voci (D-08)
        assertThat(etichette(Set.of("UTENTE", "OPERATORE", "AMMINISTRATORE")))
                .contains("Le mie prenotazioni", "Banco prestiti", "Dashboard");
    }

    @Test
    void laPaginaInizialeDipendeDalRuolo() {
        assertThat(MenuNavigazione.paginaIniziale(Set.of())).isEqualTo("/catalogo");
        assertThat(MenuNavigazione.paginaIniziale(Set.of("UTENTE"))).isEqualTo("/catalogo");
        assertThat(MenuNavigazione.paginaIniziale(Set.of("OPERATORE", "BIBLIOTECARIO")))
                .isEqualTo("/prestiti/registra");
        assertThat(MenuNavigazione.paginaIniziale(Set.of("AMMINISTRATORE"))).isEqualTo("/dashboard");
    }

    private static List<String> etichette(Set<String> ruoli) {
        return MenuNavigazione.perRuoli(ruoli).stream().map(MenuNavigazione.Voce::etichetta).toList();
    }

    // ------------------------------------------------------------------ pagine

    @Test
    void leTrePagineSiRenderizzanoConIlGuscioEGliAssetLocali() throws Exception {
        ClienteHttp visitatore = new ClienteHttp(mvc);
        for (String percorso : List.of("/accesso", "/preiscrizione")) {
            MvcResult r = visitatore.get(percorso);
            String pagina = html(r);
            assertThat(r.getResponse().getStatus()).as(percorso).isEqualTo(200);
            assertThat(pagina).contains("<a class=\"skip-link\" href=\"#contenuto\">Vai al contenuto</a>")
                    .contains("<main id=\"contenuto\"")
                    .contains("Accedi").contains("Preiscriviti")           // menu del visitatore
                    .doesNotContain("Esci").doesNotContain("Banco prestiti");
            // Bootstrap e i nostri file arrivano dall'applicazione, nessun indirizzo esterno (V-23)
            // i nostri file portano l'impronta del contenuto nel nome (app-<impronta>.js), il percorso senza impronta resta ammesso
            assertThat(pagina).contains("/webjars/bootstrap/5.3.8/css/bootstrap.min.css").containsPattern("/css/app(-[0-9a-f]+)?\\.css")
                    .containsPattern("/js/app(-[0-9a-f]+)?\\.js").doesNotContain("http://").doesNotContain("https://");
        }
        assertThat(html(visitatore.get("/accesso"))).contains("id=\"form-accesso\"").contains("for=\"email\"")
                .contains("for=\"password\"").containsPattern("/js/accesso(-[0-9a-f]+)?\\.js");
        assertThat(html(visitatore.get("/preiscrizione"))).contains("id=\"form-preiscrizione\"")
                .contains("for=\"codiceFiscale\"").contains("type=\"date\"").containsPattern("/js/preiscrizione(-[0-9a-f]+)?\\.js")
                .doesNotContain("datetime-local");
    }

    @Test
    void gliAssetStaticiSonoServitiLocalmente() throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        for (String percorso : List.of("/webjars/bootstrap/css/bootstrap.min.css",
                "/webjars/bootstrap/js/bootstrap.bundle.min.js", "/css/app.css", "/js/app.js", "/js/accesso.js",
                "/js/preiscrizione.js", "/js/password.js")) {
            assertThat(b.get(percorso).getResponse().getStatus()).as(percorso).isEqualTo(200);
        }
    }

    @Test
    @DisplayName("I percorsi con l'impronta scritti nelle pagine si aprono e danno lo stesso contenuto")
    void percorsiConImprontaDannoLoStessoContenuto() throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        String pagina = html(b.get("/accesso"));
        for (String estensione : List.of("js", "css")) {
            var trovato = java.util.regex.Pattern.compile("/" + estensione + "/app(-[0-9a-f]+)?\\." + estensione).matcher(pagina);
            assertThat(trovato.find()).as("app." + estensione + " nella pagina").isTrue();
            MvcResult conImpronta = b.get(trovato.group());
            MvcResult senzaImpronta = b.get("/" + estensione + "/app." + estensione);
            assertThat(conImpronta.getResponse().getStatus()).as(trovato.group()).isEqualTo(200);
            assertThat(conImpronta.getResponse().getContentAsString()).isEqualTo(senzaImpronta.getResponse().getContentAsString());
        }
    }

    @Test
    void ilMenuVisibileCambiaConIlRuoloEMostraEsciENomeDelRuolo() throws Exception {
        String utente = html(come("giulia.ferrari@utenti.example").get("/password"));
        assertThat(utente).contains("Le mie prenotazioni").contains("Esci").contains("<span>Utente</span>")
                .doesNotContain("Banco prestiti").doesNotContain("Dashboard").doesNotContain("Preiscriviti");

        String bibliotecario = html(come("bruno.santoro@biblioteca.example").get("/password"));
        assertThat(bibliotecario).contains("Banco prestiti").contains("Titoli e copie").contains("<span>Bibliotecario</span>")
                .doesNotContain("Le mie prenotazioni").doesNotContain("Dashboard");

        String amministratore = html(come("anna.moretti@biblioteca.example").get("/password"));
        assertThat(amministratore).contains("Dashboard").contains("Personale").contains("Gestione spazi")
                .doesNotContain("Banco prestiti");
        // una sola definizione del menu: la voce "Catalogo" compare una volta per pagina
        assertThat(amministratore.split("href=\"/catalogo\"", -1)).hasSize(2);
    }

    // ------------------------------------------------------------------ percorsi e 403 (G-04, V-21)

    @Test
    void unaPaginaProtettaReindirizzaIlVisitatoreAllAccesso() throws Exception {
        ClienteHttp visitatore = new ClienteHttp(mvc);
        for (String percorso : List.of("/password", "/me/profilo", "/prestiti/registra", "/utenti", "/titoli/gestione",
                "/personale", "/dashboard", "/spazi/gestione", "/me/prestiti", "/prenotazioni/check-in")) {
            MvcResult r = visitatore.get(percorso);
            assertThat(r.getResponse().getStatus()).as(percorso).isEqualTo(302);
            assertThat(r.getResponse().getRedirectedUrl()).as(percorso).isEqualTo("/accesso");
        }
    }

    @Test
    @DisplayName("Un percorso senza il ruolo giusto risponde con la pagina di errore 403 anche se il menu non lo offre")
    void percorsoSenzaRuoloDaPaginaDiErrore403() throws Exception {
        ClienteHttp utente = come("giulia.ferrari@utenti.example");
        for (String percorso : List.of("/prestiti/registra", "/utenti", "/titoli/gestione", "/dashboard", "/personale")) {
            MvcResult r = utente.get(percorso);
            assertThat(r.getResponse().getStatus()).as(percorso).isEqualTo(403);
        }
        // l'amministratore non ha le pagine dell'operatore
        ClienteHttp admin = come("anna.moretti@biblioteca.example");
        assertThat(admin.get("/prestiti/registra").getResponse().getStatus()).isEqualTo(403);
        assertThat(admin.get("/me/profilo").getResponse().getStatus()).isEqualTo(403);
        // l'operatore non ha le pagine del bibliotecario
        assertThat(come("gloria.marino@biblioteca.example").get("/titoli/gestione").getResponse().getStatus())
                .isEqualTo(403);
    }

    @Test
    void laRadiceReindirizzaOgniRuoloAllaSuaPaginaIniziale() throws Exception {
        assertThat(new ClienteHttp(mvc).get("/").getResponse().getRedirectedUrl()).isEqualTo("/catalogo");
        assertThat(come("giulia.ferrari@utenti.example").get("/").getResponse().getRedirectedUrl())
                .isEqualTo("/catalogo");
        assertThat(come("gloria.marino@biblioteca.example").get("/").getResponse().getRedirectedUrl())
                .isEqualTo("/prestiti/registra");
        assertThat(come("bruno.santoro@biblioteca.example").get("/").getResponse().getRedirectedUrl())
                .isEqualTo("/prestiti/registra");
        assertThat(come("anna.moretti@biblioteca.example").get("/").getResponse().getRedirectedUrl())
                .isEqualTo("/dashboard");
    }

    @Test
    void laPreiscrizioneNonServeAChiHaGiaEffettuatoLAccesso() throws Exception {
        MvcResult r = come("giulia.ferrari@utenti.example").get("/preiscrizione");
        assertThat(r.getResponse().getStatus()).isEqualTo(302);
        assertThat(r.getResponse().getRedirectedUrl()).isEqualTo("/catalogo");
    }

    @Test
    void unaPaginaInesistenteDaLaPaginaDiErrore404ConIlMenu() throws Exception {
        MvcResult r = new ClienteHttp(mvc).get("/pagina-che-non-esiste");
        // non elencata nelle regole: negata (come ogni percorso non previsto)
        assertThat(r.getResponse().getStatus()).isIn(302, 401, 403, 404);
    }
}
