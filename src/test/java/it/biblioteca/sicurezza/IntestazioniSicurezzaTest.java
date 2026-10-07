package it.biblioteca.sicurezza;

import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.sicurezza.config.SecurityConfig;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;

/**
 * Intestazioni di sicurezza (A-03, API-13): nessuna risposta si conserva ({@code Cache-Control: no-store}), in particolare
 * quelle che portano una password provvisoria (EP-08, EP-16), e ogni risposta ha una Content-Security-Policy che consente solo
 * risorse dello stesso sito, senza {@code unsafe-inline} ne' {@code unsafe-eval}.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class IntestazioniSicurezzaTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ServizioToken servizioToken;

    private ClienteHttp operatore;
    private ClienteHttp amministratore;

    @BeforeEach
    void prepara() {
        int op = AccessiDiProva.creaUtenteConTessera(jdbc, "OP");
        jdbc.update("INSERT INTO utente_ruolo (utente_id, ruolo_id) SELECT ?, id FROM ruolo WHERE nome = 'OPERATORE'", op);
        int am = AccessiDiProva.creaUtenteConTessera(jdbc, "AM");
        jdbc.update("INSERT INTO utente_ruolo (utente_id, ruolo_id) SELECT ?, id FROM ruolo WHERE nome = 'AMMINISTRATORE'", am);
        operatore = AccessiDiProva.comeId(mvc, jdbc, servizioToken, op);
        amministratore = AccessiDiProva.comeId(mvc, jdbc, servizioToken, am);
    }

    private static void senzaCache(MvcResult r, String cosa) {
        assertThat(r.getResponse().getHeader("Cache-Control")).as("Cache-Control di %s", cosa).contains("no-store");
    }

    private static void conPolitica(MvcResult r, String cosa) {
        String csp = r.getResponse().getHeader("Content-Security-Policy");
        assertThat(csp).as("Content-Security-Policy di %s", cosa).isEqualTo(SecurityConfig.POLITICA_DI_CONTENUTO);
    }

    @Test
    void leRisposteConUnaPasswordProvvisoriaNonSiConservano() throws Exception {
        MvcResult sportello = operatore.post("/api/v1/utenti",
                "{\"nome\":\"Rita\",\"cognome\":\"Neri\",\"dataNascita\":\"1990-04-02\",\"codiceFiscale\":\"NRERTI90D42H501K\",\"email\":\"rita.neri@utenti.example\"}");
        assertThat(stato(sportello)).isEqualTo(201);
        assertThat(campo(sportello, "$.passwordProvvisoria")).isNotBlank();
        senzaCache(sportello, "EP-08");
        assertThat(sportello.getResponse().getHeader("Pragma")).isEqualTo("no-cache");

        MvcResult personale = amministratore.post("/api/v1/personale",
                "{\"nome\":\"Piero\",\"cognome\":\"Gialli\",\"dataNascita\":\"1985-09-12\",\"codiceFiscale\":\"GLLPRI85P12H501L\","
                        + "\"email\":\"piero.gialli@biblioteca.example\",\"ruoli\":[\"OPERATORE\"]}");
        assertThat(stato(personale)).isEqualTo(201);
        assertThat(campo(personale, "$.passwordProvvisoria")).isNotBlank();
        senzaCache(personale, "EP-16");
    }

    @Test
    void ogniRispostaHaLaPoliticaDiContenutoSenzaInlineNeEval() throws Exception {
        ClienteHttp visitatore = new ClienteHttp(mvc);
        for (String percorso : new String[] { "/accesso", "/catalogo", "/spazi", "/js/app.js", "/css/app.css", "/api/v1/spazi",
                "/pagina-che-non-esiste" }) {
            MvcResult r = visitatore.get(percorso);
            conPolitica(r, percorso);
            senzaCache(r, percorso);
        }
        conPolitica(operatore.get("/prestiti/registra"), "/prestiti/registra");
        conPolitica(amministratore.get("/dashboard"), "/dashboard");
        conPolitica(visitatore.get("/dashboard"), "il reindirizzamento all'accesso");
        conPolitica(visitatore.get("/api/v1/utenti?q=ab"), "un 401");
        conPolitica(operatore.get("/api/v1/personale"), "un 403");

        String politica = SecurityConfig.POLITICA_DI_CONTENUTO;
        assertThat(politica).startsWith("default-src 'self'").doesNotContain("unsafe-inline").doesNotContain("unsafe-eval")
                .doesNotContain("*").contains("object-src 'none'").contains("frame-ancestors 'none'");
    }
}

