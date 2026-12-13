package it.biblioteca.prenotazioni;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.comune.config.ConfigurazioneTempo;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/** EP-45…EP-50: configurazione di spazi e risorse (RB-12, RF-SAL-06), riservata all'amministratore. */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class SpaziAdminHttpTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ClockDiProva clock;
    @Autowired
    private ServizioToken servizioToken;

    private ClienteHttp admin;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        LocalDate oggi = LocalDate.now(ConfigurazioneTempo.FUSO);
        clock.fissa((oggi.getDayOfWeek() == DayOfWeek.SUNDAY ? oggi.plusDays(1) : oggi).atTime(8, 0));
        admin = AccessiDiProva.come(mvc, jdbc, servizioToken, "Moretti");
    }

    private int spazio(String tipo) {
        return jdbc.queryForObject("SELECT id FROM spazio WHERE tipo = ?", Integer.class, tipo);
    }

    private int risorsa(String codice) {
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    private static String risorsaJson(String codice, int capienza) {
        return "{\"codice\":\"" + codice + "\",\"capienza\":" + capienza + "}";
    }

    @Test
    void siCreaUnoSpazioEiDoppioniDiNomeSiRifiutano() throws Exception {
        MvcResult r = admin.post("/api/v1/spazi", "{\"nome\":\"  Sala musica \",\"tipo\":\"SALA_STUDIO\"}");
        assertThat(stato(r)).isEqualTo(201);
        assertThat(campo(r, "$.nome")).as("il nome e' ripulito dagli spazi").isEqualTo("Sala musica");
        assertThat(campo(r, "$.tipo")).isEqualTo("SALA_STUDIO");
        assertThat(lista(r, "$.risorse")).isEmpty();
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/spazi/" + campo(r, "$.id"));
        assertErrore(admin.post("/api/v1/spazi", "{\"nome\":\"Sala musica\",\"tipo\":\"SALA_LETTURA\"}"), 409, "SPAZIO_GIA_PRESENTE");
        assertErrore(admin.post("/api/v1/spazi", "{\"nome\":\"SALA MUSICA\",\"tipo\":\"SALA_LETTURA\"}"), 409, "SPAZIO_GIA_PRESENTE");
        for (String errato : new String[] { "{}", "{\"nome\":\"\",\"tipo\":\"SALA_STUDIO\"}", "{\"nome\":\"x\"}",
                "{\"nome\":\"x\",\"tipo\":\"CORTILE\"}", "{\"nome\":\"" + "n".repeat(61) + "\",\"tipo\":\"SALA_STUDIO\"}" }) {
            assertErrore(admin.post("/api/v1/spazi", errato), 400, "RICHIESTA_NON_VALIDA");
        }
        assertThat(lista(new ClienteHttp(mvc).get("/api/v1/spazi"), "$[*].nome")).contains("Sala musica");
    }

    @Test
    void siRinominaLoSpazioSenzaCambiarneIlTipo() throws Exception {
        int studio = spazio("SALA_STUDIO");
        MvcResult r = admin.put("/api/v1/spazi/" + studio, "{\"nome\":\"Studio silenzioso\"}");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.nome")).isEqualTo("Studio silenzioso");
        assertThat(campo(r, "$.tipo")).isEqualTo("SALA_STUDIO");
        assertThat(lista(r, "$.risorse")).hasSize(20);
        // lo stesso nome sullo stesso spazio è ammesso, quello di un altro no
        assertThat(stato(admin.put("/api/v1/spazi/" + studio, "{\"nome\":\"Studio silenzioso\"}"))).isEqualTo(200);
        assertErrore(admin.put("/api/v1/spazi/" + studio, "{\"nome\":\"sala lettura\"}"), 409, "SPAZIO_GIA_PRESENTE");
        assertErrore(admin.put("/api/v1/spazi/127", "{\"nome\":\"Altro\"}"), 404, "SPAZIO_NON_TROVATO");
        assertErrore(admin.put("/api/v1/spazi/9999", "{\"nome\":\"Altro\"}"), 404, "SPAZIO_NON_TROVATO");
        assertErrore(admin.put("/api/v1/spazi/" + studio, "{\"nome\":\" \"}"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void ilPostoSingoloHaCapienzaUnoELaSalaGruppiAlmenoDue() throws Exception {
        int lettura = spazio("SALA_LETTURA");
        MvcResult r = admin.post("/api/v1/spazi/" + lettura + "/risorse", risorsaJson("L41", 1));
        assertThat(stato(r)).isEqualTo(201);
        assertThat(campo(r, "$.codice")).isEqualTo("L41");
        assertThat(campo(r, "$.attiva")).isEqualTo("true");
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/risorse/" + campo(r, "$.id"));
        assertErrore(admin.post("/api/v1/spazi/" + lettura + "/risorse", risorsaJson("L42", 2)), 409, "CAPIENZA_NON_COERENTE");
        assertErrore(admin.post("/api/v1/spazi/" + spazio("SALA_STUDIO") + "/risorse", risorsaJson("S99", 4)), 409, "CAPIENZA_NON_COERENTE");
        assertErrore(admin.post("/api/v1/spazi/" + lettura + "/risorse", risorsaJson("L41", 1)), 409, "RISORSA_GIA_PRESENTE");
        // la sala gruppi è una sola risorsa con la capienza della sala
        int gruppi = spazio("SALA_GRUPPI");
        assertErrore(admin.post("/api/v1/spazi/" + gruppi + "/risorse", risorsaJson("G02", 8)), 409, "CAPIENZA_NON_COERENTE");
        MvcResult nuovo = admin.post("/api/v1/spazi", "{\"nome\":\"Aula seminari\",\"tipo\":\"SALA_GRUPPI\"}");
        int aula = Integer.parseInt(campo(nuovo, "$.id"));
        assertErrore(admin.post("/api/v1/spazi/" + aula + "/risorse", risorsaJson("A01", 1)), 409, "CAPIENZA_NON_COERENTE");
        assertThat(stato(admin.post("/api/v1/spazi/" + aula + "/risorse", risorsaJson("A01", 20)))).isEqualTo(201);
        // lo stesso codice in due spazi diversi è ammesso
        assertThat(stato(admin.post("/api/v1/spazi/" + spazio("SALA_STUDIO") + "/risorse", risorsaJson("L41", 1)))).isEqualTo(201);
        assertErrore(admin.post("/api/v1/spazi/9999/risorse", risorsaJson("X", 1)), 404, "SPAZIO_NON_TROVATO");
        for (String errato : new String[] { "{}", risorsaJson("", 1), risorsaJson("X", 0), risorsaJson("X", 32768),
                risorsaJson("c".repeat(21), 1), "{\"codice\":\"X\"}" }) {
            assertErrore(admin.post("/api/v1/spazi/" + lettura + "/risorse", errato), 400, "RICHIESTA_NON_VALIDA");
        }
    }

    @Test
    void siModificaLaRisorsaCodiceECapienza() throws Exception {
        int l01 = risorsa("L01");
        MvcResult r = admin.put("/api/v1/risorse/" + l01, risorsaJson("L01A", 1));
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.codice")).isEqualTo("L01A");
        assertErrore(admin.put("/api/v1/risorse/" + l01, risorsaJson("L02", 1)), 409, "RISORSA_GIA_PRESENTE");
        assertThat(stato(admin.put("/api/v1/risorse/" + l01, risorsaJson("L01A", 1)))).as("stesso codice sulla stessa risorsa").isEqualTo(200);
        assertErrore(admin.put("/api/v1/risorse/" + l01, risorsaJson("L01A", 3)), 409, "CAPIENZA_NON_COERENTE");
        // la sala gruppi si può ridimensionare, restando almeno 2
        int g01 = risorsa("G01");
        MvcResult g = admin.put("/api/v1/risorse/" + g01, risorsaJson("G01", 10));
        assertThat(stato(g)).isEqualTo(200);
        assertThat(campo(g, "$.capienza")).isEqualTo("10");
        assertErrore(admin.put("/api/v1/risorse/" + g01, risorsaJson("G01", 1)), 409, "CAPIENZA_NON_COERENTE");
        assertErrore(admin.put("/api/v1/risorse/30000", risorsaJson("Z", 1)), 404, "RISORSA_NON_TROVATA");
        assertErrore(admin.put("/api/v1/risorse/99999", risorsaJson("Z", 1)), 404, "RISORSA_NON_TROVATA");
        assertErrore(admin.put("/api/v1/risorse/" + l01, "{\"codice\":\"\"}"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void chiudereUnaRisorsaContaLeConfermateFutureEleLasciaValide() throws Exception {
        LocalDateTime adesso = LocalDateTime.now(clock);
        int l05 = risorsa("L05");
        int utente = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = 'Ferrari'", Integer.class);
        LocalDate dopodomani = adesso.toLocalDate().plusDays(2);
        while (dopodomani.getDayOfWeek() == DayOfWeek.SUNDAY) {
            dopodomani = dopodomani.plusDays(1);
        }
        for (int ora : new int[] { 9, 10 }) {
            jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) VALUES (?, ?, ?, 'CONFERMATA', NOW())",
                    utente, l05, dopodomani.atTime(ora, 0));
        }
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il) "
                + "VALUES (?, ?, ?, 'ANNULLATA', NOW(), NOW())", utente, l05, dopodomani.atTime(11, 0));

        MvcResult r = admin.post("/api/v1/risorse/" + l05 + "/disattivazione");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.risorsa.attiva")).isEqualTo("false");
        assertThat(campo(r, "$.prenotazioniFutureConfermate")).isEqualTo("2");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE risorsa_id = ? AND stato = 'CONFERMATA'", Integer.class, l05))
                .as("le confermate restano").isEqualTo(2);
        // è idempotente
        assertThat(campo(admin.post("/api/v1/risorse/" + l05 + "/disattivazione"), "$.risorsa.attiva")).isEqualTo("false");
        // una risorsa chiusa non si prenota più
        ClienteHttp ferrari = AccessiDiProva.comeId(mvc, jdbc, servizioToken, utente);
        assertErrore(ferrari.post("/api/v1/prenotazioni", "{\"risorsaId\":" + l05 + ",\"inizioFascia\":\"" + dopodomani.atTime(15, 0)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")) + "\"}"), 409, "RISORSA_NON_ATTIVA");

        MvcResult riaperta = admin.post("/api/v1/risorse/" + l05 + "/attivazione");
        assertThat(stato(riaperta)).isEqualTo(200);
        assertThat(campo(riaperta, "$.attiva")).isEqualTo("true");
        assertThat(campo(admin.post("/api/v1/risorse/" + l05 + "/attivazione"), "$.attiva")).as("idempotente").isEqualTo("true");
        assertErrore(admin.post("/api/v1/risorse/99999/disattivazione"), 404, "RISORSA_NON_TROVATA");
        assertErrore(admin.post("/api/v1/risorse/99999/attivazione"), 404, "RISORSA_NON_TROVATA");
    }

    @Test
    void ilConteggioDelleFutureNonIncludeQuelleGiaIniziate() throws Exception {
        int l06 = risorsa("L06");
        int utente = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = 'Ferrari'", Integer.class);
        LocalDate oggi = LocalDateTime.now(clock).toLocalDate();
        // oggi alle 8:00 una fascia delle 9:00 è ancora futura; una del giorno feriale precedente no (il lunedì si torna a sabato: la domenica non ha fasce, ck_pren_fascia)
        LocalDate passato = oggi.minusDays(oggi.getDayOfWeek() == DayOfWeek.MONDAY ? 2 : 1);
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) VALUES (?, ?, ?, 'CONFERMATA', NOW())",
                utente, l06, oggi.atTime(9, 0));
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) VALUES (?, ?, ?, 'CONFERMATA', NOW())",
                utente, l06, passato.atTime(9, 0));
        assertThat(campo(admin.post("/api/v1/risorse/" + l06 + "/disattivazione"), "$.prenotazioniFutureConfermate")).isEqualTo("1");
    }

    // ------------------------------------------------------------------ ordine dei controlli del servizio (API-07)

    @Test
    @DisplayName("Con un codice già usato e una capienza non coerente si segnala prima il codice")
    void codiceGiaUsatoSegnalatoPrimaDellaCapienza() throws Exception {
        int lettura = spazio("SALA_LETTURA");
        int l01 = risorsa("L01");
        assertErrore("EP-47", admin.post("/api/v1/spazi/" + lettura + "/risorse", risorsaJson("L02", 3)), 409, "RISORSA_GIA_PRESENTE");
        assertErrore("EP-48", admin.put("/api/v1/risorse/" + l01, risorsaJson("L02", 3)), 409, "RISORSA_GIA_PRESENTE");
    }
}
