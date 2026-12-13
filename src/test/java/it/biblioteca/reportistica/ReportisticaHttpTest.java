package it.biblioteca.reportistica;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;

/**
 * EP-51…EP-57 su uno scenario piccolo costruito dal test, con i valori attesi calcolati a mano. Orologio fissato a
 * giovedì 15 ottobre 2026, 10:30. Utenti: A, B, C, D. I dati dimostrativi non si caricano: i numeri devono essere
 * quelli dello scenario e non altri.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ReportisticaHttpTest {

    private static final LocalDateTime ORA = LocalDateTime.of(2026, 10, 15, 10, 30);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ClockDiProva clock;
    @Autowired
    private ServizioToken servizioToken;

    private int a;
    private int b;
    private int c;
    private int d;
    private int adminId;
    private ClienteHttp admin;

    @BeforeEach
    void scenario() {
        clock.fissa(ORA);
        a = AccessiDiProva.creaUtenteConTessera(jdbc, "RA");
        b = AccessiDiProva.creaUtenteConTessera(jdbc, "RB");
        c = AccessiDiProva.creaUtenteConTessera(jdbc, "RC");
        d = AccessiDiProva.creaUtenteConTessera(jdbc, "RD");

        // KPI 7: prime attivazioni (i rinnovi non cambiano data_prima_attivazione)
        tessera(a, "2026-09-10");
        tessera(b, "2026-09-25");
        tessera(c, "2026-03-01");
        tessera(d, "2025-10-14");

        // titoli e copie
        jdbc.update("INSERT INTO genere (nome) VALUES ('Prova')");
        int genere = jdbc.queryForObject("SELECT id FROM genere", Integer.class);
        int alfa = titolo("Alfa", genere);
        int beta = titolo("Beta", genere);
        int gamma = titolo("Gamma", genere);
        int c1 = copia(alfa, "R-1");
        int c2 = copia(alfa, "R-2");
        int c3 = copia(beta, "R-3");
        int c4 = copia(beta, "R-4");
        int c5 = copia(gamma, "R-5");

        // prestiti: tre aperti (uno in ritardo: iniziato il 2 settembre scade il 2 ottobre), due chiusi
        prestito(a, c1, "2026-09-02", null);
        prestito(a, c2, "2026-09-20", null);
        prestito(b, c3, "2026-03-03", "2026-03-08");
        prestito(b, c4, "2026-10-01", null);
        prestito(d, c5, "2025-10-14", "2025-10-20");

        // risorse: due posti di lettura attivi e uno chiuso, un posto di studio, nessuna risorsa nella sala gruppi
        int l1 = risorsa("SALA_LETTURA", "L1", true);
        int l2 = risorsa("SALA_LETTURA", "L2", true);
        int l3 = risorsa("SALA_LETTURA", "L3", false);
        int s1 = risorsa("SALA_STUDIO", "S1", true);

        prenotazione(a, l1, "2026-10-12 09:00", "UTILIZZATA");
        prenotazione(b, l1, "2026-10-12 10:00", "UTILIZZATA");
        prenotazione(c, l2, "2026-10-14 18:00", "UTILIZZATA");
        prenotazione(a, s1, "2026-10-13 11:00", "UTILIZZATA");
        prenotazione(d, l2, "2026-10-13 12:00", "MANCATA_PRESENTAZIONE");
        prenotazione(b, s1, "2026-10-14 09:00", "MANCATA_PRESENTAZIONE");
        prenotazione(c, l1, "2026-10-15 09:00", "UTILIZZATA");
        prenotazione(d, l2, "2026-10-15 10:00", "UTILIZZATA");
        prenotazione(a, l1, "2026-10-16 10:00", "CONFERMATA");
        prenotazione(a, l3, "2026-10-12 14:00", "ANNULLATA");
        prenotazione(c, l1, "2026-10-05 10:00", "UTILIZZATA");
        prenotazione(d, l1, "2025-10-14 10:00", "UTILIZZATA");
        prenotazione(d, l2, "2026-10-06 10:00", "CONFERMATA");

        adminId = AccessiDiProva.creaUtenteConTessera(jdbc, "AM");
        tessera(adminId, "2020-01-01");
        jdbc.update("INSERT INTO utente_ruolo (utente_id, ruolo_id) SELECT ?, id FROM ruolo WHERE nome = 'AMMINISTRATORE'", adminId);
        accedi();
    }

    /** Il token si emette all'istante del Clock: dopo ogni spostamento indietro dell'orologio si rifà l'accesso. */
    private void accedi() {
        admin = AccessiDiProva.comeId(mvc, jdbc, servizioToken, adminId);
    }

    private void tessera(int utente, String prima) {
        jdbc.update("UPDATE tessera SET data_prima_attivazione = ?, data_inizio_validita = ? WHERE utente_id = ?", prima, prima, utente);
    }

    private int titolo(String nome, int genere) {
        jdbc.update("INSERT INTO titolo (titolo, genere_id) VALUES (?, ?)", nome, genere);
        return jdbc.queryForObject("SELECT id FROM titolo WHERE titolo = ?", Integer.class, nome);
    }

    private int copia(int titolo, String inventario) {
        jdbc.update("INSERT INTO copia (titolo_id, codice_inventario) VALUES (?, ?)", titolo, inventario);
        return jdbc.queryForObject("SELECT id FROM copia WHERE codice_inventario = ?", Integer.class, inventario);
    }

    private void prestito(int utente, int copia, String inizio, String restituzione) {
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio, data_restituzione) VALUES (?, ?, ?, ?)", utente, copia, inizio,
                restituzione);
    }

    private int risorsa(String tipo, String codice, boolean attiva) {
        jdbc.update("INSERT INTO risorsa (spazio_id, codice, capienza, attiva) SELECT id, ?, 1, ? FROM spazio WHERE tipo = ? LIMIT 1", codice,
                attiva, tipo);
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    private void prenotazione(int utente, int risorsa, String inizio, String stato) {
        String annullata = stato.equals("ANNULLATA") ? "NOW()" : "NULL";
        String checkIn = stato.equals("UTILIZZATA") ? "NOW()" : "NULL";
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il, check_in_il) VALUES (?, ?, ?, ?, NOW(), "
                + annullata + ", " + checkIn + ")", utente, risorsa, inizio + ":00", stato);
    }

    // ------------------------------------------------------------------ EP-51 … EP-53

    @Test
    void iUtentiAttiviDegliUltimiDodiciMesi() throws Exception {
        MvcResult r = admin.get("/api/v1/report/utenti-attivi");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.da")).isEqualTo("2025-10-15");
        assertThat(campo(r, "$.a")).isEqualTo("2026-10-15");
        // A e B hanno prestiti nel periodo, C e D una prenotazione utilizzata; del prestito di D (14 ottobre 2025) e della sua
        // prenotazione utilizzata di un anno fa non si tiene conto, quella confermata non conta
        assertThat(campo(r, "$.utentiAttivi")).isEqualTo("4");
        assertThat(corpo(r)).as("nessun dato personale").doesNotContain("cognome").doesNotContain("email");
    }

    @Test
    void iPrestitiPerMeseConIMesiVuotiA0() throws Exception {
        MvcResult r = admin.get("/api/v1/report/prestiti-per-mese");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(lista(r, "$.mesi")).hasSize(13);
        assertThat(campo(r, "$.mesi[0].mese")).isEqualTo("2025-10");
        assertThat(campo(r, "$.mesi[12].mese")).isEqualTo("2026-10");
        assertThat(lista(r, "$.mesi[*].prestiti")).containsExactly(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 2, 1);
        // con un periodo che comprende il prestito del 14 ottobre 2025
        MvcResult lungo = admin.get("/api/v1/report/prestiti-per-mese?da=2025-10-01&a=2025-10-31");
        assertThat(lista(lungo, "$.mesi[*].prestiti")).containsExactly(1);
        // estremi inclusi
        assertThat(lista(admin.get("/api/v1/report/prestiti-per-mese?da=2026-09-02&a=2026-09-02"), "$.mesi[*].prestiti")).containsExactly(1);
        assertThat(lista(admin.get("/api/v1/report/prestiti-per-mese?da=2026-09-03&a=2026-09-19"), "$.mesi[*].prestiti")).containsExactly(0);
    }

    @Test
    void iPrestitiInRitardoSuiPrestitiAperti() throws Exception {
        MvcResult r = admin.get("/api/v1/report/prestiti-in-ritardo");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.alla")).isEqualTo("2026-10-15");
        assertThat(campo(r, "$.prestitiAperti")).isEqualTo("3");
        assertThat(campo(r, "$.inRitardo")).isEqualTo("1");
        assertThat(campo(r, "$.percentuale")).isEqualTo("33.3");
        // il giorno della scadenza non è ancora ritardo (scadenza 2 ottobre 2026: il 2 ottobre no, il 3 sì)
        clock.fissa(LocalDateTime.of(2026, 10, 2, 9, 0));
        accedi();
        assertThat(campo(admin.get("/api/v1/report/prestiti-in-ritardo"), "$.inRitardo")).isEqualTo("0");
        clock.fissa(LocalDateTime.of(2026, 10, 3, 9, 0));
        accedi();
        assertThat(campo(admin.get("/api/v1/report/prestiti-in-ritardo"), "$.inRitardo")).isEqualTo("1");
    }

    @Test
    void senzaPrestitiApertiLaPercentualeEMancante() throws Exception {
        jdbc.update("UPDATE prestito SET data_restituzione = data_inizio WHERE data_restituzione IS NULL");
        MvcResult r = admin.get("/api/v1/report/prestiti-in-ritardo");
        assertThat(campo(r, "$.prestitiAperti")).isEqualTo("0");
        assertThat(campo(r, "$.inRitardo")).isEqualTo("0");
        assertThat(corpo(r)).contains("\"percentuale\":null");
    }

    // ------------------------------------------------------------------ EP-54, EP-55

    @Test
    void l_occupazioneContaSoloLeFasceConcluseElaSalaSenzaRisorseENonDisponibile() throws Exception {
        // 12-14 ottobre: 3 giorni × 10 fasce, tutte concluse. Lettura: 2 posti attivi (il terzo è chiuso) → 60 fasce
        MvcResult r = admin.get("/api/v1/report/occupazione?da=2026-10-12&a=2026-10-14");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(lista(r, "$.tipi[*].tipo")).containsExactly("SALA_LETTURA", "SALA_STUDIO", "SALA_GRUPPI");
        assertThat(lista(r, "$.tipi[*].fasceUtilizzate")).containsExactly(3, 1, 0);
        assertThat(lista(r, "$.tipi[*].fasceDisponibili")).containsExactly(60, 30, 0);
        assertThat(campo(r, "$.tipi[0].occupazione")).isEqualTo("5.0");
        assertThat(campo(r, "$.tipi[1].occupazione")).isEqualTo("3.3");
        assertThat(campo(r, "$.tipi[2].occupazione")).isEqualTo("null");
    }

    @Test
    void ilGiornoCorrenteContaSoloLeFasceFiniteAllOraDelClock() throws Exception {
        // fino a oggi (alle 10:30): una fascia conclusa di oggi, 9:00-10:00; quella delle 10:00 non è conclusa
        MvcResult r = admin.get("/api/v1/report/occupazione?da=2026-10-12&a=2026-10-15");
        assertThat(lista(r, "$.tipi[*].fasceDisponibili")).containsExactly(62, 31, 0);
        assertThat(lista(r, "$.tipi[*].fasceUtilizzate")).as("conta quella delle 9:00, non quella delle 10:00").containsExactly(4, 1, 0);
        assertThat(campo(r, "$.tipi[0].occupazione")).isEqualTo("6.5");
        assertThat(campo(r, "$.tipi[1].occupazione")).isEqualTo("3.2");
        // più tardi anche la fascia delle 10:00 è conclusa
        clock.fissa(LocalDateTime.of(2026, 10, 15, 11, 0));
        accedi();
        MvcResult dopo = admin.get("/api/v1/report/occupazione?da=2026-10-12&a=2026-10-15");
        assertThat(lista(dopo, "$.tipi[*].fasceUtilizzate")).containsExactly(5, 1, 0);
        assertThat(lista(dopo, "$.tipi[*].fasceDisponibili")).containsExactly(64, 32, 0);
    }

    @Test
    @DisplayName("Una risorsa chiusa non conta nel denominatore e un periodo senza fasce non dà una percentuale")
    void risorsaChiusaNonContaEPeriodoSenzaFasceVuoto() throws Exception {
        jdbc.update("UPDATE risorsa SET attiva = FALSE WHERE codice = 'L2'");
        assertThat(lista(admin.get("/api/v1/report/occupazione?da=2026-10-12&a=2026-10-14"), "$.tipi[*].fasceDisponibili"))
                .containsExactly(30, 30, 0);
        // la domenica è chiusa: nessuna fascia, quindi nessuna percentuale
        MvcResult domenica = admin.get("/api/v1/report/occupazione?da=2026-10-11&a=2026-10-11");
        assertThat(lista(domenica, "$.tipi[*].fasceDisponibili")).containsExactly(0, 0, 0);
        assertThat(lista(domenica, "$.tipi[*].occupazione")).containsExactly(null, null, null);
    }

    @Test
    void laMancataPresentazioneSuUtilizzateEMancate() throws Exception {
        MvcResult r = admin.get("/api/v1/report/mancata-presentazione?da=2026-10-12&a=2026-10-14");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.mancate")).isEqualTo("2");
        assertThat(campo(r, "$.utilizzate")).isEqualTo("4");
        assertThat(campo(r, "$.tasso")).isEqualTo("33.3");
        // la prenotazione confermata e quella annullata non contano; quella di oggi alle 10:00, già utilizzata, sì
        MvcResult fino = admin.get("/api/v1/report/mancata-presentazione?da=2026-10-12&a=2026-10-16");
        assertThat(campo(fino, "$.utilizzate")).isEqualTo("6");
        assertThat(campo(fino, "$.tasso")).isEqualTo("25.0");
        MvcResult nessuna = admin.get("/api/v1/report/mancata-presentazione?da=2026-11-01&a=2026-11-30");
        assertThat(campo(nessuna, "$.mancate")).isEqualTo("0");
        assertThat(campo(nessuna, "$.tasso")).isEqualTo("null");
    }

    // ------------------------------------------------------------------ EP-56, EP-57

    @Test
    void iTitoliPiuPrestatiInOrdineEAParitaPerTitolo() throws Exception {
        MvcResult r = admin.get("/api/v1/report/titoli-piu-prestati");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(lista(r, "$.titoli[*].titolo")).containsExactly("Alfa", "Beta");
        assertThat(lista(r, "$.titoli[*].prestiti")).containsExactly(2, 2);
        assertThat(corpo(r)).as("nessun dato personale").doesNotContain("utente").doesNotContain("cognome");
        MvcResult lungo = admin.get("/api/v1/report/titoli-piu-prestati?da=2025-10-01");
        assertThat(lista(lungo, "$.titoli[*].titolo")).containsExactly("Alfa", "Beta", "Gamma");
        assertThat(lista(lungo, "$.titoli[*].prestiti")).containsExactly(2, 2, 1);
    }

    @Test
    void laClassificaSiFermaAiPrimiDieci() throws Exception {
        int genere = jdbc.queryForObject("SELECT id FROM genere", Integer.class);
        for (int i = 1; i <= 12; i++) {
            int t = titolo("Libro " + String.format("%02d", i), genere);
            int cp = copia(t, "X-" + i);
            prestito(a, cp, "2026-08-01", "2026-08-02");
        }
        MvcResult r = admin.get("/api/v1/report/titoli-piu-prestati");
        List<String> titoli = lista(r, "$.titoli[*].titolo");
        assertThat(titoli).hasSize(10);
        assertThat(titoli.subList(0, 2)).containsExactly("Alfa", "Beta");
        assertThat(titoli.get(2)).isEqualTo("Libro 01");
        assertThat(titoli.get(9)).isEqualTo("Libro 08");
    }

    @Test
    void leNuoveIscrizioniContanoLaPrimaAttivazioneENonIRinnovi() throws Exception {
        // un rinnovo anticipato di A: la data di inizio validità cambia, la prima attivazione no
        jdbc.update("UPDATE tessera SET data_inizio_validita = '2026-10-10' WHERE utente_id = ?", a);
        MvcResult r = admin.get("/api/v1/report/nuove-iscrizioni");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(lista(r, "$.mesi")).hasSize(13);
        assertThat(lista(r, "$.mesi[*].nuove")).containsExactly(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 2, 0);
        assertThat(lista(admin.get("/api/v1/report/nuove-iscrizioni?da=2025-10-01&a=2025-10-31"), "$.mesi[*].nuove")).containsExactly(1);
    }

    // ------------------------------------------------------------------ periodo e accesso

    @Test
    void ilPeriodoNonValidoDa400SottoICampi() throws Exception {
        for (String url : List.of("prestiti-per-mese", "occupazione", "mancata-presentazione", "titoli-piu-prestati", "nuove-iscrizioni")) {
            MvcResult invertito = admin.get("/api/v1/report/" + url + "?da=2026-05-02&a=2026-05-01");
            assertErrore(invertito, 400, "RICHIESTA_NON_VALIDA");
            assertThat(campo(invertito, "$.campi[0].campo")).isEqualTo("a");
            assertErrore(admin.get("/api/v1/report/" + url + "?da=2020-01-01&a=2026-01-01"), 400, "RICHIESTA_NON_VALIDA");
            assertErrore(admin.get("/api/v1/report/" + url + "?da=ieri"), 400, "RICHIESTA_NON_VALIDA");
            assertErrore(admin.get("/api/v1/report/" + url + "?a=2026-02-30"), 400, "RICHIESTA_NON_VALIDA");
            assertThat(stato(admin.get("/api/v1/report/" + url + "?da=2021-10-15&a=2026-10-15"))).as("5 anni esatti").isEqualTo(200);
        }
        // un solo estremo: l'altro si ricava
        assertThat(campo(admin.get("/api/v1/report/prestiti-per-mese?a=2026-03-31"), "$.da")).isEqualTo("2025-03-31");
        assertThat(campo(admin.get("/api/v1/report/prestiti-per-mese?da=2026-01-01"), "$.a")).isEqualTo("2026-10-15");
    }

    @Test
    void soloLAmministratoreVedeIReport() throws Exception {
        ClienteHttp utente = AccessiDiProva.comeId(mvc, jdbc, servizioToken, a);
        assertErrore(utente.get("/api/v1/report/utenti-attivi"), 403, "ACCESSO_NEGATO");
        assertErrore(new ClienteHttp(mvc).get("/api/v1/report/utenti-attivi"), 401, "NON_AUTENTICATO");
    }
}
