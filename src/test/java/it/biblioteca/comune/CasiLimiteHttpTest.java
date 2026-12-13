package it.biblioteca.comune;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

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
import it.biblioteca.test.Json;
import it.biblioteca.test.ScriptSql;

/**
 * Casi limite di 4.4 che gli altri test HTTP non coprono (V-19, RB-04, RB-10, RB-12, RB-13, RB-16): tutte le copie di un
 * titolo in prestito, una sala interamente occupata, la tessera che scade oggi o è scaduta ieri, la tessera in attesa e
 * l'utente bloccato per ritardo davanti a una prenotazione, la domenica, e un errore interno su un endpoint vero. Gli altri
 * casi limite sono già provati: la tabella è in {@code docs/03-test/4.4_Casi_limite.md}. I giorni sono quelli di
 * {@code PrenotazioniHttpTest}: {@code G0} è oggi (o domani se oggi è domenica), {@code g(n)} l'n-esimo giorno di apertura
 * dopo {@code G0}; l'orologio è fissato alle 8:00 di {@code G0}.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class CasiLimiteHttpTest {

    private static final DateTimeFormatter ISTANTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final LocalDate REALE = LocalDate.now(ConfigurazioneTempo.FUSO);
    private static final LocalDate G0 = REALE.getDayOfWeek() == DayOfWeek.SUNDAY ? REALE.plusDays(1) : REALE;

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

    private static LocalDate g(int n) {
        LocalDate d = G0;
        for (int i = 0; i < n; i++) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                d = d.plusDays(1);
            }
        }
        return d;
    }

    private static String iso(LocalDateTime t) {
        return t.format(ISTANTE);
    }

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        clock.fissa(G0.atTime(8, 0));
    }

    private ClienteHttp come(String cognome) {
        return AccessiDiProva.come(mvc, jdbc, servizioToken, cognome);
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private int risorsa(String codice) {
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    private MvcResult prenota(ClienteHttp c, int risorsaId, LocalDateTime inizio) throws Exception {
        return c.post("/api/v1/prenotazioni", Json.oggetto("risorsaId", risorsaId, "inizioFascia", iso(inizio)));
    }

    private MvcResult presta(ClienteHttp operatore, String cognome, String inventario) throws Exception {
        return operatore.post("/api/v1/prestiti", Json.oggetto("utenteId", utente(cognome), "codiceInventario", inventario));
    }

    /** La tessera attivata in modo che scada alla data indicata (compresa): inizio = scadenza meno 12 mesi. */
    private void tesseraScadeIl(String cognome, LocalDate scadenza) {
        jdbc.update("UPDATE tessera SET data_prima_attivazione = ?, data_inizio_validita = ? WHERE utente_id = ?", scadenza.minusMonths(12),
                scadenza.minusMonths(12), utente(cognome));
    }

    // ------------------------------------------------------------------ RB-06, RB-07: tutte le copie in prestito

    @Test
    @DisplayName("Con tutte le copie in prestito il titolo non è disponibile e nessun altro prestito riesce")
    void tutteLeCopieInPrestitoTitoloNonDisponibile() throws Exception {
        ClienteHttp operatore = come("Marino");
        ClienteHttp visitatore = new ClienteHttp(mvc);
        MvcResult prima = visitatore.get("/api/v1/titoli?q=promessi");
        assertThat(campo(prima, "$.contenuto[0].copieInServizio")).as("3 copie, nessuna ritirata").isEqualTo("3");
        assertThat(campo(prima, "$.contenuto[0].copieDisponibili")).as("INV-000001 e INV-000002 sono gia' in prestito").isEqualTo("1");

        MvcResult ultima = presta(operatore, "Costa", "INV-000003");
        assertThat(stato(ultima)).as(corpo(ultima)).isEqualTo(201);
        MvcResult dopo = visitatore.get("/api/v1/titoli?q=promessi");
        assertThat(campo(dopo, "$.contenuto[0].copieDisponibili")).as("tutte in prestito").isEqualTo("0");
        assertThat(campo(dopo, "$.contenuto[0].copieInServizio")).isEqualTo("3");
        assertThat(campo(visitatore.get("/api/v1/titoli?q=promessi&soloDisponibili=true"), "$.totaleElementi"))
                .as("con il filtro «solo disponibili» il titolo non compare").isEqualTo("0");

        for (String inventario : new String[] { "INV-000001", "INV-000002", "INV-000003" }) {
            assertErrore(inventario, presta(operatore, "Fontana", inventario), 409, "COPIA_GIA_IN_PRESTITO");
        }
        // una restituzione riporta il titolo tra i disponibili
        assertThat(stato(operatore.post("/api/v1/prestiti/restituzioni", Json.oggetto("codiceInventario", "INV-000002")))).isEqualTo(200);
        assertThat(campo(visitatore.get("/api/v1/titoli?q=promessi"), "$.contenuto[0].copieDisponibili")).isEqualTo("1");
        assertThat(lista(visitatore.get("/api/v1/titoli?q=promessi&soloDisponibili=true"), "$.contenuto[*].titolo"))
                .containsExactly("I promessi sposi");
    }

    // ------------------------------------------------------------------ RB-16: una sala interamente occupata

    @Test
    @DisplayName("Una sala con tutti i posti prenotati non offre risorse libere e un annullamento ne libera uno")
    void salaPienaSenzaRisorseLibereFinoAUnAnnullamento() throws Exception {
        ClienteHttp admin = come("Moretti");
        MvcResult spazio = admin.post("/api/v1/spazi", Json.oggetto("nome", "Sala piccola", "tipo", "SALA_LETTURA"));
        assertThat(stato(spazio)).as(corpo(spazio)).isEqualTo(201);
        int spazioId = Integer.parseInt(campo(spazio, "$.id"));
        int p01 = Integer.parseInt(campo(admin.post("/api/v1/spazi/" + spazioId + "/risorse", Json.oggetto("codice", "P01", "capienza", 1)), "$.id"));
        int p02 = Integer.parseInt(campo(admin.post("/api/v1/spazi/" + spazioId + "/risorse", Json.oggetto("codice", "P02", "capienza", 1)), "$.id"));
        LocalDateTime fascia = g(3).atTime(10, 0);
        String urlRisorse = "/api/v1/disponibilita/risorse?spazioId=" + spazioId + "&inizioFascia=" + iso(fascia);
        ClienteHttp visitatore = new ClienteHttp(mvc);
        assertThat(lista(visitatore.get(urlRisorse), "$[*].codice")).containsExactly("P01", "P02");

        ClienteHttp ferrari = come("Ferrari");
        MvcResult primo = prenota(ferrari, p01, fascia);
        assertThat(stato(primo)).as(corpo(primo)).isEqualTo(201);
        assertThat(stato(prenota(come("Esposito"), p02, fascia))).isEqualTo(201);

        assertThat(lista(visitatore.get(urlRisorse), "$")).as("sala piena: nessuna risorsa libera").isEmpty();
        MvcResult fasce = visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + spazioId + "&data=" + g(3));
        assertThat(lista(fasce, "$.fasce[?(@.inizioFascia=='" + iso(fascia) + "')].risorseLibere")).containsExactly(0);
        assertThat(lista(fasce, "$.fasce[?(@.inizioFascia=='" + iso(g(3).atTime(11, 0)) + "')].risorseLibere")).containsExactly(2);
        ClienteHttp costa = come("Costa");
        assertErrore("posto 1 occupato", prenota(costa, p01, fascia), 409, "RISORSA_GIA_PRENOTATA");
        assertErrore("posto 2 occupato", prenota(costa, p02, fascia), 409, "RISORSA_GIA_PRENOTATA");

        assertThat(stato(ferrari.post("/api/v1/prenotazioni/" + campo(primo, "$.id") + "/annullamento"))).isEqualTo(200);
        assertThat(lista(visitatore.get(urlRisorse), "$[*].codice")).containsExactly("P01");
        assertThat(stato(prenota(costa, p01, fascia))).as("il posto liberato si puo' prenotare").isEqualTo(201);
    }

    // ------------------------------------------------------------------ RB-04: la tessera davanti a prestiti e prenotazioni

    @Test
    void unaTesseraInAttesaNonPrenotaESenzaPrenotazioneInDatabase() throws Exception {
        MvcResult r = prenota(come("Greco"), risorsa("L25"), g(3).atTime(10, 0));
        assertErrore(r, 409, "TESSERA_NON_VALIDA");
        assertThat(campo(r, "$.messaggio")).startsWith("Tessera in attesa");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE utente_id = ?", Integer.class, utente("Greco"))).isZero();
    }

    @Test
    void laTesseraCheScadeOggiPrestaEPrenotaQuellaScadutaIeriNo() throws Exception {
        ClienteHttp operatore = come("Marino");
        tesseraScadeIl("Costa", G0);
        MvcResult prestito = presta(operatore, "Costa", "INV-000005");
        assertThat(stato(prestito)).as("scade oggi: valida (corpo %s)".formatted(corpo(prestito))).isEqualTo(201);
        assertThat(stato(prenota(come("Costa"), risorsa("L25"), g(3).atTime(10, 0)))).as("scade oggi: prenota").isEqualTo(201);

        tesseraScadeIl("Fontana", G0.minusDays(1));
        assertErrore("prestito, scaduta ieri", presta(operatore, "Fontana", "INV-000006"), 409, "TESSERA_NON_VALIDA");
        assertErrore("prenotazione, scaduta ieri", prenota(come("Fontana"), risorsa("L26"), g(3).atTime(10, 0)), 409, "TESSERA_NON_VALIDA");
    }

    // ------------------------------------------------------------------ RB-10, RB-13

    @Test
    void unUtenteBloccatoPerRitardoPrenotaAncoraGliSpazi() throws Exception {
        assertErrore("il prestito e' rifiutato", presta(come("Marino"), "Ricci", "INV-000005"), 409, "UTENTE_BLOCCATO_PER_RITARDO");
        MvcResult r = prenota(come("Ricci"), risorsa("L26"), g(3).atTime(11, 0));
        assertThat(stato(r)).as("RB-10: le prenotazioni degli spazi restano consentite (%s)".formatted(corpo(r))).isEqualTo(201);
    }

    @Test
    void laDomenicaNonSiPrenotaNeppureDentroLaFinestraDiSetteGiorni() throws Exception {
        LocalDate domenica = G0.plusDays(7 - G0.getDayOfWeek().getValue());
        assertThat(domenica.getDayOfWeek()).isEqualTo(DayOfWeek.SUNDAY);
        for (int ora : new int[] { 9, 10, 18 }) {
            assertErrore("domenica alle " + ora, prenota(come("Ferrari"), risorsa("L25"), domenica.atTime(ora, 0)), 409, "FASCIA_NON_VALIDA");
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE inizio_fascia >= ? AND inizio_fascia < ?", Integer.class,
                domenica.atStartOfDay(), domenica.plusDays(1).atStartOfDay())).isZero();
    }

    // ------------------------------------------------------------------ ERRORE_INTERNO su un endpoint vero

    @Test
    @DisplayName("Un errore del database su un endpoint vero dà 500 ERRORE_INTERNO senza dettagli e con l'identificativo della richiesta")
    void erroreDelDatabaseDa500SenzaDettagli() throws Exception {
        String id = "3f2b6c1e-8d4a-4b7e-9c10-5a6d7e8f9a0b";
        jdbc.execute("RENAME TABLE genere TO genere_provvisorio");
        MvcResult r;
        MvcResult senzaId;
        try {
            r = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/generi")
                    .header("X-Request-Id", id)).andReturn();
            senzaId = new ClienteHttp(mvc).get("/api/v1/generi");
        } finally {
            jdbc.execute("RENAME TABLE genere_provvisorio TO genere");
        }
        assertErrore(r, 500, "ERRORE_INTERNO");
        assertThat(r.getResponse().getHeader("X-Request-Id")).isEqualTo(id);
        assertThat(campo(r, "$.messaggio")).isEqualTo("Si è verificato un errore interno. Riprova tra poco.");
        assertThat(campo(r, "$.percorso")).isEqualTo("/api/v1/generi");
        assertThat(campo(r, "$.campi")).isEqualTo("null");
        assertThat(corpo(r)).as("nessun dettaglio interno").doesNotContain("genere").doesNotContain("SQL").doesNotContain("Exception")
                .doesNotContain("at it.biblioteca");
        assertThat(senzaId.getResponse().getHeader("X-Request-Id")).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
        assertThat(stato(new ClienteHttp(mvc).get("/api/v1/generi"))).as("dopo il ripristino l'endpoint funziona").isEqualTo(200);
    }
}
