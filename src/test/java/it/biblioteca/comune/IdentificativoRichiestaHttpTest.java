package it.biblioteca.comune;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;

/**
 * X-Request-Id con l'applicazione vera: il filtro gira prima della sicurezza, quindi anche 401 e 403 (CSRF compreso) hanno
 * l'intestazione, il CSRF e i codici di stato restano quelli di prima, e l'identificativo compare nelle righe di log.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class IdentificativoRichiestaHttpTest {

    private static final String FORMA_UUID = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

    @Autowired
    private MockMvc mvc;

    @Test
    void ognunaDelleRispostePortaLIdentificativoCheIlBrowserHaMandato() throws Exception {
        String id = UUID.randomUUID().toString();
        MvcResult pagina = mvc.perform(get("/accesso").header("X-Request-Id", id)).andReturn();
        assertThat(pagina.getResponse().getStatus()).isEqualTo(200);
        assertThat(pagina.getResponse().getHeader("X-Request-Id")).isEqualTo(id);

        MvcResult nonAutenticato = mvc.perform(get("/api/v1/utenti").param("q", "ab").header("X-Request-Id", id)).andReturn();
        assertThat(nonAutenticato.getResponse().getStatus()).isEqualTo(401);
        assertThat(nonAutenticato.getResponse().getContentAsString()).contains("NON_AUTENTICATO");
        assertThat(nonAutenticato.getResponse().getHeader("X-Request-Id")).isEqualTo(id);
    }

    @Test
    void senzaIntestazioneLaRispostaNeHaUnoNuovo() throws Exception {
        MvcResult r = mvc.perform(get("/api/v1/spazi")).andReturn();
        assertThat(r.getResponse().getHeader("X-Request-Id")).matches(FORMA_UUID);
    }

    @Test
    void ilCsrfMancanteDaSempre403EConservaLIdentificativo() throws Exception {
        ClienteHttp browser = new ClienteHttp(mvc).visitaPaginaPubblica();
        MvcResult r = browser.senzaCsrf().post("/api/v1/autenticazione/accesso",
                "{\"email\":\"a@b.example\",\"password\":\"PasswordDemo1\"}");
        assertThat(r.getResponse().getStatus()).isEqualTo(403);
        assertThat(r.getResponse().getContentAsString()).contains("ACCESSO_NEGATO");
        assertThat(r.getResponse().getHeader("X-Request-Id")).matches(FORMA_UUID);
    }

    @Test
    void ilCsrfCorrettoFunzionaComePrimaEIlLogHaLIdentificativo(CapturedOutput log) throws Exception {
        ClienteHttp browser = new ClienteHttp(mvc).visitaPaginaPubblica();
        MvcResult r = browser.post("/api/v1/autenticazione/accesso",
                "{\"email\":\"non.esiste@utenti.example\",\"password\":\"PasswordDemo1\"}");
        assertThat(r.getResponse().getStatus()).as("credenziali errate, non CSRF").isEqualTo(401);
        assertThat(r.getResponse().getContentAsString()).contains("CREDENZIALI_ERRATE");
        String id = r.getResponse().getHeader("X-Request-Id");
        assertThat(id).matches(FORMA_UUID);
        assertThat(log.getAll()).contains("[" + id + "]").contains("-> 401 CREDENZIALI_ERRATE");
    }

    @Test
    @DisplayName("Un errore 400 viene registrato con l'identificativo mandato dal browser")
    void errore400NelLogConIdentificativoDelBrowser(CapturedOutput log) throws Exception {
        String id = UUID.randomUUID().toString();
        MvcResult r = mvc.perform(get("/api/v1/titoli").param("pagina", "abc").header("X-Request-Id", id)).andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(400);
        assertThat(log.getAll()).contains("[" + id + "]").contains("GET /api/v1/titoli -> 400 RICHIESTA_NON_VALIDA, campi: [pagina]")
                .doesNotContain("abc");
    }
}
