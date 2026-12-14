package it.biblioteca.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Flusso HTTP completo di accesso, cookie, CSRF, password provvisoria e ordine dei controlli (API-07, API-08, API-09,
 * V-13, V-14), con le password e gli hash dei dati dimostrativi (login con PasswordDemo1).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class AutenticazioneHttpTest {

    static final String PASSWORD_DEMO = "PasswordDemo1";
    static final String AMMINISTRATORE = "anna.moretti@biblioteca.example";
    static final String BIBLIOTECARIO = "bruno.santoro@biblioteca.example";
    static final String OPERATORE = "gloria.marino@biblioteca.example";
    static final String UTENTE = "giulia.ferrari@utenti.example";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JwtDecoder jwtDecoder;
    @Autowired
    private ClockDiProva clock;

    private ClienteHttp browser;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        browser = new ClienteHttp(mvc);
    }

    static String corpo(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString();
    }

    static String campo(MvcResult r, String percorso) throws Exception {
        Object valore = JsonPath.read(corpo(r), percorso);
        return String.valueOf(valore);
    }

    private void assertErrore(MvcResult r, int stato, String codice) throws Exception {
        assertThat(r.getResponse().getStatus()).as(corpo(r)).isEqualTo(stato);
        assertThat(campo(r, "$.codice")).isEqualTo(codice);
        assertThat(campo(r, "$.messaggio")).isNotBlank();
        assertThat(campo(r, "$.percorso")).startsWith("/");
        assertThat(campo(r, "$.istante")).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}.*");
        it.biblioteca.test.RegistroErrori.registra(r, stato, codice);
    }

    private ClienteHttp accedutoComeDa(String email) throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        MvcResult r = b.accedi(email, PASSWORD_DEMO);
        assertThat(r.getResponse().getStatus()).as(corpo(r)).isEqualTo(200);
        return b;
    }

    // ------------------------------------------------------------------ accesso e cookie

    @Test
    void gliHashDeiDatiDimostrativiSonoAccettatiDalBCryptDiSpring() throws Exception {
        List<String> email = jdbc.queryForList("SELECT email FROM utente ORDER BY id", String.class);
        assertThat(email).hasSize(20);
        for (String indirizzo : email) {
            MvcResult r = new ClienteHttp(mvc).accedi(indirizzo, PASSWORD_DEMO);
            assertThat(r.getResponse().getStatus()).as(indirizzo).isEqualTo(200);
        }
    }

    @Test
    void l_accessoImpostaIlCookieDelTokenEIlCookieXsrf() throws Exception {
        MvcResult pagina = browser.visitaPaginaPubblica().get("/accesso");
        String xsrf = pagina.getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("XSRF-TOKEN=")).findFirst().orElse(null);
        // la prima GET porta già il cookie XSRF-TOKEN (token "differito"), leggibile dal JavaScript
        assertThat(browser.cookie(ClienteHttp.COOKIE_XSRF)).isNotBlank();

        MvcResult r = browser.accedi(UTENTE, PASSWORD_DEMO);
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        String cookie = r.getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("BIBLIOTECA_TOKEN=")).findFirst().orElseThrow();
        assertThat(cookie).contains("HttpOnly").contains("SameSite=Lax").contains("Path=/")
                .contains("Max-Age=28800").doesNotContain("Secure"); // 8 ore; senza HTTPS niente Secure
        assertThat(r.getResponse().getHeaders("Set-Cookie")).as("nessuna sessione lato server")
                .noneMatch(h -> h.startsWith("JSESSIONID"));
        assertThat(campo(r, "$.nome")).isEqualTo("Giulia");
        assertThat(campo(r, "$.ruoli")).isEqualTo("[\"UTENTE\"]");
        assertThat(campo(r, "$.cambioPasswordRichiesto")).isEqualTo("false");
        assertThat(corpo(r)).as("il token non esce nel corpo").doesNotContain("eyJ").doesNotContain("token");
        assertThat(xsrf == null || !xsrf.contains("HttpOnly")).isTrue();
        // il cookie XSRF resta lo stesso dopo le richieste autenticate: nessuna richiesta lo cancella o lo cambia
        String prima = browser.cookie(ClienteHttp.COOKIE_XSRF);
        MvcResult autenticata = browser.get("/api/v1/me/profilo");
        assertThat(autenticata.getResponse().getHeaders("Set-Cookie")).noneMatch(h -> h.startsWith("XSRF-TOKEN"));
        assertThat(browser.cookie(ClienteHttp.COOKIE_XSRF)).isEqualTo(prima);
    }

    @Test
    void ilTokenPortaIClaimPrevisti() throws Exception {
        MvcResult r = browser.accedi(BIBLIOTECARIO, PASSWORD_DEMO);
        Jwt jwt = jwtDecoder.decode(browser.cookie(ClienteHttp.COOKIE_TOKEN));
        assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
        assertThat(jwt.getSubject()).isEqualTo(campo(r, "$.id"));
        assertThat(jwt.getClaimAsStringList("ruoli")).containsExactly("BIBLIOTECARIO");
        assertThat(jwt.getClaims()).doesNotContainKey("cambio_password");
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofHours(8));
    }

    @Test
    @DisplayName("Le credenziali errate hanno lo stesso messaggio per email inesistente e password errata")
    void credenzialiErrateStessoMessaggioPerEmailEPassword() throws Exception {
        MvcResult passwordErrata = browser.accedi(UTENTE, "sbagliata-123");
        MvcResult emailInesistente = new ClienteHttp(mvc).accedi("nessuno@utenti.example", PASSWORD_DEMO);

        assertErrore(passwordErrata, 401, "CREDENZIALI_ERRATE");
        assertErrore(emailInesistente, 401, "CREDENZIALI_ERRATE");
        assertThat(campo(passwordErrata, "$.messaggio")).isEqualTo(campo(emailInesistente, "$.messaggio"));
        assertThat(browser.cookie(ClienteHttp.COOKIE_TOKEN)).isNull();
    }

    @Test
    void unAccountDisattivatoDa403SoloDopoAverVerificatoLaPassword() throws Exception {
        jdbc.update("UPDATE utente SET attivo = FALSE WHERE email = ?", UTENTE);
        assertErrore(browser.accedi(UTENTE, "sbagliata-123"), 401, "CREDENZIALI_ERRATE");
        assertErrore(browser.accedi(UTENTE, PASSWORD_DEMO), 403, "ACCOUNT_DISATTIVATO");
        assertThat(browser.cookie(ClienteHttp.COOKIE_TOKEN)).isNull();
    }

    @Test
    void ilCorpoNonValidoDa400ConIlCampo() throws Exception {
        browser.visitaPaginaPubblica();
        MvcResult r = browser.post("/api/v1/autenticazione/accesso", "{\"email\":\"\",\"password\":\"x\"}");
        assertErrore(r, 400, "RICHIESTA_NON_VALIDA");
        assertThat(campo(r, "$.campi[0].campo")).isEqualTo("email");
        assertThat(campo(r, "$.campi[0].messaggio")).isEqualTo("Inserisci l'email");
        MvcResult senzaPassword = browser.post("/api/v1/autenticazione/accesso", "{\"email\":\"" + UTENTE + "\",\"password\":\"\"}");
        assertErrore(senzaPassword, 400, "RICHIESTA_NON_VALIDA");
        assertThat(campo(senzaPassword, "$.campi[0].messaggio")).isEqualTo("Inserisci la password");
        // gli altri @NotBlank senza messaggio proprio usano ValidationMessages.properties
        MvcResult senzaNome = browser.post("/api/v1/preiscrizioni", PREISCRIZIONE.replace("\"nome\":\"Mario\"", "\"nome\":\"\""));
        assertErrore(senzaNome, 400, "RICHIESTA_NON_VALIDA");
        assertThat(campo(senzaNome, "$.campi[0].campo")).isEqualTo("nome");
        assertThat(campo(senzaNome, "$.campi[0].messaggio")).isEqualTo("Campo obbligatorio");
    }

    // ------------------------------------------------------------------ CSRF (V-14)

    @Test
    void ilTokenCsrfEObbligatorioAncheSuAccessoEPreiscrizione() throws Exception {
        browser.visitaPaginaPubblica();
        String accesso = "{\"email\":\"" + UTENTE + "\",\"password\":\"" + PASSWORD_DEMO + "\"}";
        assertErrore(browser.senzaCsrf().post("/api/v1/autenticazione/accesso", accesso), 403, "ACCESSO_NEGATO");
        assertErrore(browser.conCsrfErrato("valore-sbagliato").post("/api/v1/autenticazione/accesso", accesso), 403,
                "ACCESSO_NEGATO");
        assertThat(browser.conCsrf().post("/api/v1/autenticazione/accesso", accesso).getResponse().getStatus())
                .isEqualTo(200);

        ClienteHttp anonimo = new ClienteHttp(mvc).visitaPaginaPubblica();
        assertErrore(anonimo.senzaCsrf().post("/api/v1/preiscrizioni", PREISCRIZIONE), 403, "ACCESSO_NEGATO");
        assertThat(anonimo.conCsrf().post("/api/v1/preiscrizioni", PREISCRIZIONE).getResponse().getStatus())
                .isEqualTo(201);
    }

    // ------------------------------------------------------------------ ordine dei controlli (API-07)

    @Test
    void ilVisitatoreRiceve401AncheSenzaTokenCsrf() throws Exception {
        // 401 prima di 403: il CSRF (che dà 403) non maschera la mancanza di accesso
        assertErrore(browser.senzaCsrf().post("/api/v1/utenti", UTENTE_NUOVO), 401, "NON_AUTENTICATO");
        browser.visitaPaginaPubblica();
        assertErrore(browser.conCsrf().post("/api/v1/utenti", UTENTE_NUOVO), 401, "NON_AUTENTICATO");
        assertErrore(browser.get("/api/v1/personale"), 401, "NON_AUTENTICATO");
        assertErrore(browser.get("/api/v1/me/profilo"), 401, "NON_AUTENTICATO");
        assertErrore(browser.get("/api/v1/percorso-che-non-esiste"), 401, "NON_AUTENTICATO");
    }

    @Test
    void dopoIl401VengonoIlRuoloEIlCsrfEPoiLaValidazione() throws Exception {
        ClienteHttp utente = accedutoComeDa(UTENTE);
        assertErrore(utente.post("/api/v1/utenti", UTENTE_NUOVO), 403, "ACCESSO_NEGATO");           // ruolo
        ClienteHttp operatore = accedutoComeDa(OPERATORE);
        assertErrore(operatore.senzaCsrf().post("/api/v1/utenti", UTENTE_NUOVO), 403, "ACCESSO_NEGATO"); // CSRF
        assertErrore(operatore.conCsrf().post("/api/v1/utenti", "{\"nome\":\"\"}"), 400, "RICHIESTA_NON_VALIDA");
        assertThat(operatore.post("/api/v1/utenti", UTENTE_NUOVO).getResponse().getStatus()).isEqualTo(201);
    }

    @Test
    @DisplayName("La gerarchia dei ruoli dà al bibliotecario le funzioni dell'operatore, ma non all'amministratore")
    void gerarchiaDeiRuoliIncludeOperatoreNelBibliotecario() throws Exception {
        assertThat(accedutoComeDa(BIBLIOTECARIO).get("/api/v1/utenti?q=Rossi").getResponse().getStatus()).isEqualTo(200);
        assertThat(accedutoComeDa(OPERATORE).get("/api/v1/utenti?q=Rossi").getResponse().getStatus()).isEqualTo(200);
        assertErrore(accedutoComeDa(AMMINISTRATORE).get("/api/v1/utenti?q=Rossi"), 403, "ACCESSO_NEGATO");
        // l'inverso: l'operatore non ha le funzioni del bibliotecario né dell'amministratore
        assertErrore(accedutoComeDa(OPERATORE).get("/api/v1/personale"), 403, "ACCESSO_NEGATO");
        assertThat(accedutoComeDa(AMMINISTRATORE).get("/api/v1/personale").getResponse().getStatus()).isEqualTo(200);
        assertErrore(accedutoComeDa(BIBLIOTECARIO).get("/api/v1/personale"), 403, "ACCESSO_NEGATO");
    }

    // ------------------------------------------------------------------ preiscrizione solo da anonimo (V-13)

    @Test
    void ilGestoreFinaleDei500LasciaAlloStatoProprioDiSpringIl404() throws Exception {
        assertThat(browser.get("/js/non-esiste.js").getResponse().getStatus()).as("risorsa statica mancante").isEqualTo(404);
    }

    @Test
    void laPreiscrizioneEPerGliAnonimiESenzaLocation() throws Exception {
        ClienteHttp anonimo = new ClienteHttp(mvc).visitaPaginaPubblica();
        MvcResult r = anonimo.post("/api/v1/preiscrizioni", PREISCRIZIONE);
        assertThat(r.getResponse().getStatus()).as(corpo(r)).isEqualTo(201);
        assertThat(r.getResponse().getHeader("Location")).isNull();
        assertThat(campo(r, "$.tessera.situazione")).isEqualTo("IN_ATTESA");

        // chi ha già effettuato l'accesso, qualunque ruolo, riceve 403
        for (String email : List.of(UTENTE, OPERATORE, BIBLIOTECARIO, AMMINISTRATORE)) {
            assertErrore(accedutoComeDa(email).post("/api/v1/preiscrizioni", PREISCRIZIONE.replace("RSSMRA90D12H501X",
                    "BNCLRA80B41H501Y").replace("mario.nuovo", "altro")), 403, "ACCESSO_NEGATO");
        }
    }

    // ------------------------------------------------------------------ uscita (A-05)

    @Test
    void l_uscitaCancellaIlCookieMaNonRevocaIlToken() throws Exception {
        ClienteHttp utente = accedutoComeDa(UTENTE);
        String token = utente.cookie(ClienteHttp.COOKIE_TOKEN);
        assertThat(utente.get("/api/v1/me/profilo").getResponse().getStatus()).isEqualTo(200);

        MvcResult uscita = utente.post("/api/v1/autenticazione/uscita");
        assertThat(uscita.getResponse().getStatus()).isEqualTo(204);
        assertThat(uscita.getResponse().getHeaders("Set-Cookie")).anyMatch(h -> h.startsWith("BIBLIOTECA_TOKEN=")
                && h.contains("Max-Age=0"));
        assertErrore(utente.get("/api/v1/me/profilo"), 401, "NON_AUTENTICATO");

        // limite noto (A-05): chi ha copiato il token lo può ancora usare fino alla scadenza
        utente.impostaCookie(ClienteHttp.COOKIE_TOKEN, token);
        assertThat(utente.get("/api/v1/me/profilo").getResponse().getStatus()).isEqualTo(200);
    }

    // ------------------------------------------------------------------ scadenza e alterazione del token

    @Test
    @DisplayName("Un token scaduto equivale a nessun accesso e le rotte pubbliche restano raggiungibili")
    void tokenScadutoEquivaleANessunAccesso() throws Exception {
        ClienteHttp utente = accedutoComeDa(UTENTE);
        LocalDateTime adesso = LocalDateTime.now(it.biblioteca.comune.config.ConfigurazioneTempo.FUSO);

        clock.fissa(adesso.plusHours(8).minusMinutes(1));
        assertThat(utente.get("/api/v1/me/profilo").getResponse().getStatus()).as("a 7h59").isEqualTo(200);

        clock.fissa(adesso.plusHours(8).plusSeconds(5));
        assertErrore(utente.get("/api/v1/me/profilo"), 401, "NON_AUTENTICATO");
        assertThat(utente.get("/api/v1/titoli").getResponse().getStatus()).as("pubblica: non 401").isNotEqualTo(401);
        MvcResult pagina = utente.get("/prestiti");
        assertThat(pagina.getResponse().getStatus()).isEqualTo(302);
        assertThat(pagina.getResponse().getRedirectedUrl()).isEqualTo("/accesso?scaduta");
    }

    @Test
    void unTokenAlteratoNonVale() throws Exception {
        ClienteHttp utente = accedutoComeDa(UTENTE);
        String token = utente.cookie(ClienteHttp.COOKIE_TOKEN);
        utente.impostaCookie(ClienteHttp.COOKIE_TOKEN, token.substring(0, token.length() - 3) + "AAA");
        assertErrore(utente.get("/api/v1/me/profilo"), 401, "NON_AUTENTICATO");
        assertThat(utente.get("/api/v1/titoli").getResponse().getStatus()).isNotEqualTo(401);
        // il token non si accetta nell'intestazione Authorization (A-02: solo cookie)
        ClienteHttp altro = new ClienteHttp(mvc);
        MvcResult r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .get("/api/v1/me/profilo").header("Authorization", "Bearer " + token)).andReturn();
        assertErrore(r, 401, "NON_AUTENTICATO");
        assertThat(altro.cookie(ClienteHttp.COOKIE_TOKEN)).isNull();
    }

    // ------------------------------------------------------------------ password provvisoria (A-04, API-09)

    @Test
    @DisplayName("Con la password provvisoria tutto è 403 tranne accesso, uscita, password e sessione")
    void passwordProvvisoriaTuttoE403TranneAutenticazione() throws Exception {
        ClienteHttp operatore = accedutoComeDa(OPERATORE);
        MvcResult registrazione = operatore.post("/api/v1/utenti", UTENTE_NUOVO);
        assertThat(registrazione.getResponse().getStatus()).as(corpo(registrazione)).isEqualTo(201);
        assertThat(registrazione.getResponse().getHeader("Location")).startsWith("/api/v1/utenti/");
        String provvisoria = campo(registrazione, "$.passwordProvvisoria");
        assertThat(provvisoria).hasSize(12);

        ClienteHttp nuovo = new ClienteHttp(mvc);
        MvcResult accesso = nuovo.accedi("mario.nuovo@example.it", provvisoria);
        assertThat(accesso.getResponse().getStatus()).isEqualTo(200);
        assertThat(campo(accesso, "$.cambioPasswordRichiesto")).isEqualTo("true");
        assertThat(jwtDecoder.decode(nuovo.cookie(ClienteHttp.COOKIE_TOKEN)).<Boolean>getClaim("cambio_password"))
                .isTrue();

        // qualunque altra chiamata, anche pubblica o con ruolo insufficiente: prima di tutto CAMBIO_PASSWORD_RICHIESTO
        assertErrore(nuovo.get("/api/v1/me/profilo"), 403, "CAMBIO_PASSWORD_RICHIESTO");
        assertErrore(nuovo.get("/api/v1/titoli"), 403, "CAMBIO_PASSWORD_RICHIESTO");
        assertErrore(nuovo.get("/api/v1/personale"), 403, "CAMBIO_PASSWORD_RICHIESTO");
        assertErrore(nuovo.senzaCsrf().post("/api/v1/preiscrizioni", PREISCRIZIONE), 403, "CAMBIO_PASSWORD_RICHIESTO");
        nuovo.conCsrf();
        // le pagine mandano il browser alla pagina del cambio password
        MvcResult pagina = nuovo.get("/catalogo");
        assertThat(pagina.getResponse().getStatus()).isEqualTo(302);
        assertThat(pagina.getResponse().getRedirectedUrl()).isEqualTo("/password");

        // EP-04 e EP-02 funzionano
        MvcResult sessione = nuovo.get("/api/v1/autenticazione/sessione");
        assertThat(sessione.getResponse().getStatus()).isEqualTo(200);
        assertThat(campo(sessione, "$.cambioPasswordRichiesto")).isEqualTo("true");

        // EP-03: password attuale errata, nuova uguale, nuova troppo corta, poi quella buona
        String url = "/api/v1/autenticazione/password";
        assertErrore(nuovo.put(url, cambio("sbagliata-123", "nuova-password-1")), 409, "PASSWORD_ATTUALE_ERRATA");
        assertErrore(nuovo.put(url, cambio(provvisoria, provvisoria)), 409, "PASSWORD_NON_CAMBIATA");
        MvcResult corta = nuovo.put(url, cambio(provvisoria, "corta"));
        assertErrore(corta, 400, "RICHIESTA_NON_VALIDA");
        assertThat(campo(corta, "$.campi[0].campo")).isEqualTo("passwordNuova");
        assertThat(nuovo.put(url, cambio(provvisoria, "x".repeat(73))).getResponse().getStatus())
                .as("73 byte: oltre il limite di BCrypt").isEqualTo(400);
        MvcResult cambiata = nuovo.put(url, cambio(provvisoria, "nuova-password-1"));
        assertThat(cambiata.getResponse().getStatus()).isEqualTo(204);
        assertThat(cambiata.getResponse().getHeaders("Set-Cookie")).anyMatch(h -> h.startsWith("BIBLIOTECA_TOKEN="));
        assertThat(jwtDecoder.decode(nuovo.cookie(ClienteHttp.COOKIE_TOKEN)).getClaims())
                .doesNotContainKey("cambio_password");

        // adesso è un utente come gli altri; la vecchia password non vale più
        assertThat(nuovo.get("/api/v1/me/profilo").getResponse().getStatus()).isEqualTo(200);
        assertErrore(new ClienteHttp(mvc).accedi("mario.nuovo@example.it", provvisoria), 401, "CREDENZIALI_ERRATE");
        assertThat(new ClienteHttp(mvc).accedi("mario.nuovo@example.it", "nuova-password-1").getResponse().getStatus())
                .isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT cambio_password_richiesto FROM utente WHERE email = ?", Boolean.class,
                "mario.nuovo@example.it")).isFalse();
    }

    @Test
    void ancheIlPersonaleSenzaRuoloUtentePuoCambiarePassword() throws Exception {
        ClienteHttp admin = accedutoComeDa(AMMINISTRATORE);
        MvcResult creato = admin.post("/api/v1/personale", "{\"nome\":\"Luca\",\"cognome\":\"Neri\","
                + "\"dataNascita\":\"1980-01-01\",\"codiceFiscale\":\"NRELCU80A01H501A\","
                + "\"email\":\"luca.neri@biblioteca.example\",\"ruoli\":[\"OPERATORE\"]}");
        assertThat(creato.getResponse().getStatus()).as(corpo(creato)).isEqualTo(201);
        String provvisoria = campo(creato, "$.passwordProvvisoria");

        ClienteHttp luca = new ClienteHttp(mvc);
        assertThat(luca.accedi("luca.neri@biblioteca.example", provvisoria).getResponse().getStatus()).isEqualTo(200);
        assertThat(luca.put("/api/v1/autenticazione/password", cambio(provvisoria, "password-di-luca-1"))
                .getResponse().getStatus()).isEqualTo(204);
        assertThat(luca.get("/api/v1/utenti?q=Rossi").getResponse().getStatus()).isEqualTo(200);
    }

    private static String cambio(String attuale, String nuova) {
        return "{\"passwordAttuale\":\"" + attuale + "\",\"passwordNuova\":\"" + nuova + "\"}";
    }

    static final String PREISCRIZIONE = "{\"nome\":\"Mario\",\"cognome\":\"Rossi\",\"dataNascita\":\"1990-04-12\","
            + "\"codiceFiscale\":\"RSSMRA90D12H501X\",\"email\":\"mario.nuovo.preiscritto@example.it\","
            + "\"password\":\"password-lunga-1\"}";

    static final String UTENTE_NUOVO = "{\"nome\":\"Mario\",\"cognome\":\"Nuovo\",\"dataNascita\":\"1990-04-12\","
            + "\"codiceFiscale\":\"NVUMRA90D12H501X\",\"email\":\"mario.nuovo@example.it\"}";

    // ------------------------------------------------------------------ sessione (EP-04)

    @Test
    void laSessioneDaIdentitaERuoliDelTokenSenzaDatiRiservati() throws Exception {
        MvcResult r = accedutoComeDa(UTENTE).get("/api/v1/autenticazione/sessione");
        assertThat(r.getResponse().getStatus()).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.id")).isEqualTo(String.valueOf(jdbc.queryForObject("SELECT id FROM utente WHERE email = ?", Integer.class, UTENTE)));
        assertThat(campo(r, "$.nome")).isEqualTo("Giulia");
        assertThat(campo(r, "$.cognome")).isEqualTo("Ferrari");
        assertThat(JsonPath.<List<String>>read(corpo(r), "$.ruoli")).containsExactly("UTENTE");
        assertThat(campo(r, "$.cambioPasswordRichiesto")).isEqualTo("false");
        assertThat(corpo(r)).doesNotContain("password").doesNotContain("email").doesNotContain("codiceFiscale");
        assertThat(JsonPath.<List<String>>read(corpo(accedutoComeDa(AMMINISTRATORE).get("/api/v1/autenticazione/sessione")), "$.ruoli"))
                .containsExactly("AMMINISTRATORE");
    }
}
