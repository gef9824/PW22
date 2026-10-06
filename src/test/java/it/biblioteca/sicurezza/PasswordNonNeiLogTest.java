package it.biblioteca.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * V-17: ne' le password provvisorie (EP-08, EP-16) ne' quelle scelte dall'utente compaiono nei log, nemmeno con i
 * livelli DEBUG e TRACE di applicazione, Spring (web, security) e Hibernate (istruzioni SQL e valori associati).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "logging.level.root=DEBUG",
        "logging.level.it.biblioteca=TRACE",
        "logging.level.org.springframework.web=TRACE",
        "logging.level.org.springframework.security=TRACE",
        "logging.level.org.hibernate.SQL=DEBUG",
        "logging.level.org.hibernate.orm.jdbc.bind=TRACE" })
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class PasswordNonNeiLogTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;

    @Test
    void nessunaPasswordFinisceNeiLog(CapturedOutput log) throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");

        ClienteHttp operatore = new ClienteHttp(mvc);
        assertThat(operatore.accedi(AutenticazioneHttpTest.OPERATORE, AutenticazioneHttpTest.PASSWORD_DEMO)
                .getResponse().getStatus()).isEqualTo(200);
        MvcResult registrazione = operatore.post("/api/v1/utenti", AutenticazioneHttpTest.UTENTE_NUOVO);
        String provvisoriaUtente = JsonPath.read(registrazione.getResponse().getContentAsString(), "$.passwordProvvisoria");

        ClienteHttp admin = new ClienteHttp(mvc);
        admin.accedi(AutenticazioneHttpTest.AMMINISTRATORE, AutenticazioneHttpTest.PASSWORD_DEMO);
        MvcResult account = admin.post("/api/v1/personale", "{\"nome\":\"Luca\",\"cognome\":\"Neri\","
                + "\"dataNascita\":\"1980-01-01\",\"codiceFiscale\":\"NRELCU80A01H501A\","
                + "\"email\":\"luca.neri@biblioteca.example\",\"ruoli\":[\"OPERATORE\"]}");
        String provvisoriaPersonale = JsonPath.read(account.getResponse().getContentAsString(), "$.passwordProvvisoria");

        ClienteHttp nuovo = new ClienteHttp(mvc);
        nuovo.accedi("mario.nuovo@example.it", provvisoriaUtente);
        nuovo.put("/api/v1/autenticazione/password", "{\"passwordAttuale\":\"" + provvisoriaUtente
                + "\",\"passwordNuova\":\"scelta-dall-utente-77\"}");
        new ClienteHttp(mvc).accedi("mario.nuovo@example.it", "password-sbagliata-99"); // accesso rifiutato
        ClienteHttp anonimo = new ClienteHttp(mvc).visitaPaginaPubblica();
        anonimo.post("/api/v1/preiscrizioni", AutenticazioneHttpTest.PREISCRIZIONE
                .replace("password-lunga-1", "preiscrizione-segreta-5"));

        String tuttoIlLog = log.getAll();
        assertThat(tuttoIlLog).as("i log di prova non sono vuoti").contains("it.biblioteca");
        for (String segreto : new String[] { provvisoriaUtente, provvisoriaPersonale, AutenticazioneHttpTest.PASSWORD_DEMO,
                "scelta-dall-utente-77", "password-sbagliata-99", "preiscrizione-segreta-5" }) {
            assertThat(tuttoIlLog).as("nei log compare una password").doesNotContain(segreto);
        }
    }
}
