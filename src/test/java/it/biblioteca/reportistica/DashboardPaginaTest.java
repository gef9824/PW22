package it.biblioteca.reportistica;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/** S-17 (UC-20): la pagina della dashboard e il suo JavaScript, solo per l'amministratore, con risorse tutte locali (V-23). */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class DashboardPaginaTest {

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

    @Test
    void l_amministratoreVedeLaDashboardConTuttiGliElementi() throws Exception {
        MvcResult r = come("anna.moretti@biblioteca.example").get("/dashboard");
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        String html = r.getResponse().getContentAsString();
        assertThat(html).contains("<h1", "Dashboard", "id=\"form-periodo\"", "id=\"da\"", "id=\"a\"", "k-utenti-attivi", "k-ritardo", "k-mancata",
                "k-iscrizioni", "g-prestiti", "g-iscrizioni", "l-occupazione", "tb-titoli");
        assertThat(html).containsPattern("/js/dashboard(-[0-9a-f]+)?\\.js").containsPattern("/js/app(-[0-9a-f]+)?\\.js");
        assertThat(html).as("menu e guscio dal frammento comune").contains("Biblioteca Civica").contains("skip-link");
        assertThat(html).as("nessuna risorsa fuori dal server").doesNotContain("http://").doesNotContain("https://")
                .doesNotContain("cdn.");
    }

    @Test
    void ilJavaScriptEServitoEUsaSoloLeApiDiReport() throws Exception {
        MvcResult r = new ClienteHttp(mvc).get("/js/dashboard.js");
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        String js = r.getResponse().getContentAsString();
        for (String ep : new String[] { "utenti-attivi", "prestiti-in-ritardo", "mancata-presentazione", "nuove-iscrizioni", "prestiti-per-mese",
                "occupazione", "titoli-piu-prestati" }) {
            assertThat(js).contains(ep);
        }
        assertThat(js).as("i dati non entrano nella pagina come HTML").doesNotContain("innerHTML").doesNotContain("insertAdjacentHTML")
                .doesNotContain("document.write");
    }

    @Test
    void gliAltriRuoliNonLaVedono() throws Exception {
        assertThat(come("giulia.ferrari@utenti.example").get("/dashboard").getResponse().getStatus()).isEqualTo(403);
        assertThat(come("bruno.santoro@biblioteca.example").get("/dashboard").getResponse().getStatus()).isEqualTo(403);
        assertThat(new ClienteHttp(mvc).get("/dashboard").getResponse().getStatus()).isEqualTo(302);
    }
}
