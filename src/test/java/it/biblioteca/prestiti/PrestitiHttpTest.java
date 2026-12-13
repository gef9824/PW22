package it.biblioteca.prestiti;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;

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
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * EP-32…EP-36 sui dati dimostrativi: ordine dei controlli di SD-1, RB-04, RB-06…RB-11 con i casi limite (5° e 6°
 * prestito, giorno 30 e 31, 15 e 16 giorni di ritardo), restituzione sempre consentita, elenchi e storico.
 *
 * <p>Utenti dei dati dimostrativi: Ferrari 1 prestito; Esposito 2; Romano 5 (limite); Colombo 2, uno in ritardo di 5
 * giorni; Ricci in ritardo di 20 giorni (bloccata); Greco e Bruno con tessera in attesa; Gallo e Conti con tessera
 * scaduta; Mancini, Costa, Fontana con tessera valida. Copie in prestito: INV-1, 2, 4, 7, 9, 13, 15, 17, 19, 21, 24;
 * INV-27 è ritirata.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class PrestitiHttpTest {

    private static final String PASSWORD = "PasswordDemo1";
    private static final LocalDate OGGI_APP = LocalDate.now(ConfigurazioneTempo.FUSO);

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    private ClienteHttp operatore;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        operatore = accedutoComeDa("gloria.marino@biblioteca.example");
    }

    private ClienteHttp accedutoComeDa(String email) throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        assertThat(stato(b.accedi(email, PASSWORD))).isEqualTo(200);
        return b;
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private static String inv(int n) {
        return "INV-" + String.format("%06d", n);
    }

    private MvcResult presta(int utenteId, String codice) throws Exception {
        return operatore.post("/api/v1/prestiti", "{\"utenteId\":" + utenteId + ",\"codiceInventario\":\"" + codice + "\"}");
    }

    private MvcResult restituisci(String codice, Boolean ritira) throws Exception {
        return operatore.post("/api/v1/prestiti/restituzioni", "{\"codiceInventario\":\"" + codice + "\""
                + (ritira == null ? "" : ",\"ritiraCopia\":" + ritira) + "}");
    }

    private int aperti(int utenteId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM prestito WHERE utente_id = ? AND data_restituzione IS NULL",
                Integer.class, utenteId);
    }

    // ------------------------------------------------------------------ EP-32: prestito

    @Test
    @DisplayName("Il prestito dura trenta giorni e diventa visibile al catalogo e al personale")
    void prestitoDiTrentaGiorniVisibileACatalogoEPersonale() throws Exception {
        int mancini = utente("Mancini");
        MvcResult r = presta(mancini, inv(3));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/prestiti/aperti?codiceInventario=INV-000003");
        assertThat(campo(r, "$.dataInizio")).isEqualTo(OGGI_APP.toString());
        assertThat(campo(r, "$.dataScadenza")).as("RB-09: 30 giorni").isEqualTo(OGGI_APP.plusDays(30).toString());
        assertThat(campo(r, "$.dataRestituzione")).isEqualTo("null");
        assertThat(campo(r, "$.inRitardo")).isEqualTo("false");
        assertThat(campo(r, "$.giorniDiRitardo")).isEqualTo("0");
        assertThat(campo(r, "$.utente.cognome")).isEqualTo("Mancini");
        assertThat(campo(r, "$.copia.codiceInventario")).isEqualTo("INV-000003");
        assertThat(campo(r, "$.copia.titolo.titolo")).isEqualTo("I promessi sposi");
        assertThat(jdbc.queryForObject("SELECT data_scadenza FROM prestito WHERE id = ?", LocalDate.class,
                Integer.valueOf(campo(r, "$.id")))).as("la colonna generata coincide").isEqualTo(OGGI_APP.plusDays(30));

        // la copia è ora in prestito: lo dicono EP-31, EP-33 e la scheda del titolo
        assertThat(campo(operatore.get("/api/v1/copie?codiceInventario=INV-000003"), "$.inPrestito")).isEqualTo("true");
        MvcResult aperto = operatore.get("/api/v1/prestiti/aperti?codiceInventario=inv-000003");
        assertThat(stato(aperto)).isEqualTo(200);
        assertThat(campo(aperto, "$.utente.id")).isEqualTo(String.valueOf(mancini));
        ClienteHttp visitatore = new ClienteHttp(mvc);
        assertThat(campo(visitatore.get("/api/v1/titoli?q=promessi"), "$.contenuto[0].copieDisponibili")).isEqualTo("0");
    }

    @Test
    void gliErroriSeguonoLOrdineDiSd1() throws Exception {
        int mancini = utente("Mancini");
        // 404 utente prima di tutto, anche con copia inesistente
        assertErrore(presta(99999, "NON-ESISTE"), 404, "UTENTE_NON_TROVATO");
        // un account di solo personale non è un utente
        assertErrore(presta(utente("Moretti"), inv(3)), 404, "UTENTE_NON_TROVATO");
        assertErrore(presta(utente("Santoro"), inv(3)), 404, "UTENTE_NON_TROVATO");

        // poi la tessera (RB-04), anche con copia inesistente o ritirata
        MvcResult inAttesa = presta(utente("Greco"), "NON-ESISTE");
        assertErrore(inAttesa, 409, "TESSERA_NON_VALIDA");
        assertThat(campo(inAttesa, "$.messaggio")).isEqualTo("Tessera in attesa di attivazione.");
        MvcResult scaduta = presta(utente("Gallo"), inv(27));
        assertErrore(scaduta, 409, "TESSERA_NON_VALIDA");
        assertThat(campo(scaduta, "$.messaggio")).startsWith("Tessera scaduta il ");
        assertErrore(presta(utente("Conti"), inv(3)), 409, "TESSERA_NON_VALIDA"); // scaduta ieri

        // poi il blocco per ritardo (RB-10) e il tetto (RB-08), prima di guardare la copia
        assertErrore(presta(utente("Ricci"), "NON-ESISTE"), 409, "UTENTE_BLOCCATO_PER_RITARDO");
        assertErrore(presta(utente("Romano"), "NON-ESISTE"), 409, "LIMITE_PRESTITI_RAGGIUNTO");
        assertErrore(presta(utente("Romano"), inv(3)), 409, "LIMITE_PRESTITI_RAGGIUNTO");

        // infine la copia: inesistente, ritirata (RB-06), già in prestito (RB-07)
        assertErrore(presta(mancini, "NON-ESISTE"), 404, "COPIA_NON_TROVATA");
        assertErrore(presta(mancini, inv(27)), 409, "COPIA_RITIRATA");
        assertErrore(presta(mancini, inv(1)), 409, "COPIA_GIA_IN_PRESTITO");
        assertThat(aperti(mancini)).as("nessun dato modificato dai rifiuti").isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prestito", Integer.class)).isEqualTo(26);
    }

    @Test
    void ilCodiceDellaCopiaNonDistingueLeMaiuscole() throws Exception {
        MvcResult r = presta(utente("Mancini"), "inv-000003");
        assertThat(stato(r)).isEqualTo(201);
        assertThat(campo(r, "$.copia.codiceInventario")).isEqualTo("INV-000003");
    }

    @Test
    void ilCorpoNonValidoDa400() throws Exception {
        for (String corpoErrato : List.of("{}", "{\"utenteId\":0,\"codiceInventario\":\"X\"}",
                "{\"utenteId\":-3,\"codiceInventario\":\"X\"}", "{\"utenteId\":\"abc\",\"codiceInventario\":\"X\"}",
                "{\"utenteId\":5}", "{\"codiceInventario\":\"X\"}", "{\"utenteId\":5,\"codiceInventario\":\"  \"}",
                "{\"utenteId\":5,\"codiceInventario\":\"" + "x".repeat(21) + "\"}", "non json")) {
            assertErrore(operatore.post("/api/v1/prestiti", corpoErrato), 400, "RICHIESTA_NON_VALIDA");
        }
    }

    @Test
    void ilQuintoPrestitoEAmmessoIlSestoNo() throws Exception {
        int costa = utente("Costa");
        List<Integer> libere = List.of(3, 5, 6, 8, 10, 11);
        for (int i = 0; i < 5; i++) {
            assertThat(stato(presta(costa, inv(libere.get(i))))).as("prestito n. %d", i + 1).isEqualTo(201);
        }
        assertThat(aperti(costa)).isEqualTo(5);
        assertErrore(presta(costa, inv(libere.get(5))), 409, "LIMITE_PRESTITI_RAGGIUNTO");
        assertThat(aperti(costa)).isEqualTo(5);

        // con una restituzione il sesto è possibile
        assertThat(stato(restituisci(inv(3), null))).isEqualTo(200);
        assertThat(stato(presta(costa, inv(libere.get(5))))).isEqualTo(201);
    }

    @Test
    @DisplayName("Il blocco per ritardo scatta dal giorno 16 e cessa con la restituzione")
    void bloccoPerRitardoDalGiorno16CessaConLaRestituzione() throws Exception {
        int costa = utente("Costa");
        // scaduto da 15 giorni (inizio oggi-45): ancora consentito
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) SELECT ?, id, DATE_SUB(CURDATE(), INTERVAL 45 DAY) "
                + "FROM copia WHERE codice_inventario = ?", costa, inv(3));
        assertThat(stato(presta(costa, inv(5)))).as("15 giorni di ritardo").isEqualTo(201);
        // scaduto da 16 giorni (inizio oggi-46): bloccato
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) SELECT ?, id, DATE_SUB(CURDATE(), INTERVAL 46 DAY) "
                + "FROM copia WHERE codice_inventario = ?", costa, inv(6));
        assertErrore(presta(costa, inv(8)), 409, "UTENTE_BLOCCATO_PER_RITARDO");

        // la restituzione è sempre consentita anche da bloccato (RB-11) e il blocco cessa da solo
        MvcResult r = restituisci(inv(6), null);
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.dataRestituzione")).isEqualTo(OGGI_APP.toString());
        assertThat(stato(presta(costa, inv(8)))).isEqualTo(201);
    }

    @Test
    void unRitardoLieveNonImpediscePrestiti() throws Exception {
        // Colombo ha un prestito scaduto da 5 giorni: può ancora prendere libri
        assertThat(stato(presta(utente("Colombo"), inv(3)))).isEqualTo(201);
    }

    // ------------------------------------------------------------------ EP-34: restituzione

    @Test
    void laRestituzioneChiudeIlPrestitoENonSiRipete() throws Exception {
        int ferrari = utente("Ferrari");
        MvcResult r = restituisci(inv(2), null);
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.dataRestituzione")).isEqualTo(OGGI_APP.toString());
        assertThat(aperti(ferrari)).isZero();
        assertThat(campo(operatore.get("/api/v1/copie?codiceInventario=INV-000002"), "$.inPrestito")).isEqualTo("false");
        assertThat(campo(operatore.get("/api/v1/copie?codiceInventario=INV-000002"), "$.ritirata")).as("senza ritiro resta in servizio").isEqualTo("false");

        assertErrore(restituisci(inv(2), null), 409, "NESSUN_PRESTITO_APERTO");   // già restituita
        assertErrore(restituisci(inv(3), false), 409, "NESSUN_PRESTITO_APERTO");  // copia mai prestata
        assertErrore(restituisci("NON-ESISTE", null), 404, "COPIA_NON_TROVATA");
        assertErrore(operatore.post("/api/v1/prestiti/restituzioni", "{}"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.post("/api/v1/prestiti/restituzioni", "{\"codiceInventario\":\"X\",\"ritiraCopia\":\"forse\"}"), 400,
                "RICHIESTA_NON_VALIDA");

        // dopo la restituzione la stessa copia può essere prestata a un altro
        assertThat(stato(presta(utente("Mancini"), inv(2)))).isEqualTo(201);
    }

    @Test
    void laRestituzioneEConsentitaConTesseraScadutaEUtenteBloccato() throws Exception {
        // Ricci: tessera valida ma bloccata per ritardo (20 giorni)
        MvcResult bloccata = restituisci(inv(24), null);
        assertThat(stato(bloccata)).as(corpo(bloccata)).isEqualTo(200);
        assertThat(campo(bloccata, "$.giorniDiRitardo")).as("la restituzione mostra il ritardo che aveva").isEqualTo("0");
        assertThat(stato(presta(utente("Ricci"), inv(3)))).as("il blocco e' cessato").isEqualTo(201);

        // Gallo: tessera scaduta
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) SELECT ?, id, DATE_SUB(CURDATE(), INTERVAL 10 DAY) "
                + "FROM copia WHERE codice_inventario = ?", utente("Gallo"), inv(5));
        assertThat(stato(restituisci(inv(5), null))).as("tessera scaduta: restituzione sempre consentita").isEqualTo(200);
    }

    @Test
    void conRitiraCopiaLaCopiaEsceDalServizioNellaStessaTransazione() throws Exception {
        MvcResult r = restituisci(inv(7), true); // smarrita o danneggiata
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        MvcResult copia = operatore.get("/api/v1/copie?codiceInventario=INV-000007");
        assertThat(campo(copia, "$.ritirata")).isEqualTo("true");
        assertThat(campo(copia, "$.inPrestito")).isEqualTo("false");
        assertThat(aperti(utente("Esposito"))).isEqualTo(1);
        assertErrore(presta(utente("Mancini"), inv(7)), 409, "COPIA_RITIRATA");
        // il titolo ha una copia in servizio in meno
        assertThat(campo(new ClienteHttp(mvc).get("/api/v1/titoli?q=nome rosa"), "$.contenuto[0].copieInServizio")).isEqualTo("2");
        // il blocco di Ricci cessa anche se la copia è smarrita: restituzione con ritiro del suo volume
        assertThat(stato(restituisci(inv(24), true))).isEqualTo(200);
        assertThat(stato(presta(utente("Ricci"), inv(3)))).isEqualTo(201);
    }

    // ------------------------------------------------------------------ EP-33, EP-35, EP-36

    @Test
    void ilPrestitoApertoDiUnaCopiaMostraRitardoEUtente() throws Exception {
        MvcResult r = operatore.get("/api/v1/prestiti/aperti?codiceInventario=INV-000017");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.utente.cognome")).isEqualTo("Colombo");
        assertThat(campo(r, "$.inRitardo")).isEqualTo("true");
        assertThat(campo(r, "$.giorniDiRitardo")).isEqualTo("5");
        assertThat(campo(r, "$.dataScadenza")).isEqualTo(OGGI_APP.minusDays(5).toString());
        assertErrore(operatore.get("/api/v1/prestiti/aperti?codiceInventario=INV-000003"), 404, "PRESTITO_APERTO_NON_TROVATO");
        assertErrore(operatore.get("/api/v1/prestiti/aperti?codiceInventario=NON-ESISTE"), 404, "COPIA_NON_TROVATA");
        assertErrore(operatore.get("/api/v1/prestiti/aperti"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void ilGiornoDellaScadenzaNonEInRitardoIlGiornoDopoSi() throws Exception {
        int costa = utente("Costa");
        // inizio oggi-30: scade oggi (non in ritardo); inizio oggi-31: scaduto ieri (1 giorno di ritardo)
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) SELECT ?, id, DATE_SUB(CURDATE(), INTERVAL 30 DAY) "
                + "FROM copia WHERE codice_inventario = ?", costa, inv(3));
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) SELECT ?, id, DATE_SUB(CURDATE(), INTERVAL 31 DAY) "
                + "FROM copia WHERE codice_inventario = ?", costa, inv(5));
        MvcResult giorno30 = operatore.get("/api/v1/prestiti/aperti?codiceInventario=INV-000003");
        assertThat(campo(giorno30, "$.inRitardo")).isEqualTo("false");
        assertThat(campo(giorno30, "$.dataScadenza")).isEqualTo(OGGI_APP.toString());
        MvcResult giorno31 = operatore.get("/api/v1/prestiti/aperti?codiceInventario=INV-000005");
        assertThat(campo(giorno31, "$.inRitardo")).isEqualTo("true");
        assertThat(campo(giorno31, "$.giorniDiRitardo")).isEqualTo("1");

        List<String> inRitardo = lista(operatore.get("/api/v1/prestiti?stato=IN_RITARDO&utenteId=" + costa),
                "$.contenuto[*].copia.codiceInventario");
        assertThat(inRitardo).containsExactly("INV-000005");
    }

    @Test
    void ElencoDeiPrestitiInCorsoEInRitardo() throws Exception {
        MvcResult tutti = operatore.get("/api/v1/prestiti");
        assertThat(campo(tutti, "$.totaleElementi")).as("prestiti aperti dei dati dimostrativi").isEqualTo("11");
        List<String> scadenze = lista(tutti, "$.contenuto[*].dataScadenza");
        assertThat(scadenze).isSorted();

        MvcResult inRitardo = operatore.get("/api/v1/prestiti?stato=IN_RITARDO");
        assertThat(lista(inRitardo, "$.contenuto[*].utente.cognome")).containsExactly("Ricci", "Colombo");
        assertThat(lista(inRitardo, "$.contenuto[*].giorniDiRitardo")).containsExactly(20, 5);

        MvcResult diRomano = operatore.get("/api/v1/prestiti?utenteId=" + utente("Romano"));
        assertThat(campo(diRomano, "$.totaleElementi")).isEqualTo("5");

        MvcResult pagina = operatore.get("/api/v1/prestiti?dimensione=4&pagina=2");
        assertThat(campo(pagina, "$.totalePagine")).isEqualTo("3");
        assertThat(lista(pagina, "$.contenuto")).hasSize(3);
        assertThat(corpo(pagina)).doesNotContain("\"content\"").doesNotContain("pageable");
        assertThat(campo(operatore.get("/api/v1/prestiti?utenteId=999999"), "$.totaleElementi")).isEqualTo("0");

        // i conclusi non sono disponibili al personale (RNF-04)
        assertErrore(operatore.get("/api/v1/prestiti?stato=CONCLUSI"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prestiti?stato=boh"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prestiti?utenteId=-1"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prestiti?dimensione=101"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void iMieiPrestitiEloStoricoLetture() throws Exception {
        ClienteHttp giulia = accedutoComeDa("giulia.ferrari@utenti.example");
        MvcResult inCorso = giulia.get("/api/v1/me/prestiti");
        assertThat(lista(inCorso, "$.contenuto[*].copia.codiceInventario")).containsExactly("INV-000002");
        assertThat(campo(inCorso, "$.contenuto[0].dataScadenza")).isEqualTo(OGGI_APP.plusDays(20).toString());
        assertThat(corpo(inCorso)).as("senza l'utente").doesNotContain("\"utente\"");

        MvcResult storico = giulia.get("/api/v1/me/prestiti?stato=CONCLUSI");
        assertThat(lista(storico, "$.contenuto[*].copia.codiceInventario")).as("dal piu' recente").containsExactly("INV-000010", "INV-000005");
        assertThat(campo(storico, "$.contenuto[0].dataRestituzione")).isEqualTo(OGGI_APP.minusDays(70).toString());

        // l'utente vede solo i propri; con la tessera scaduta il profilo dei prestiti resta consultabile
        ClienteHttp gallo = accedutoComeDa("andrea.gallo@utenti.example");
        assertThat(lista(gallo.get("/api/v1/me/prestiti?stato=CONCLUSI"), "$.contenuto[*].copia.codiceInventario"))
                .containsExactly("INV-000022", "INV-000011");
        // nessun prestito: elenco vuoto, non un errore
        MvcResult nessuno = accedutoComeDa("martina.costa@utenti.example").get("/api/v1/me/prestiti");
        assertThat(stato(nessuno)).isEqualTo(200);
        assertThat(campo(nessuno, "$.totaleElementi")).isEqualTo("0");
        assertThat(lista(nessuno, "$.contenuto")).isEmpty();
        assertErrore(giulia.get("/api/v1/me/prestiti?stato=TUTTI"), 400, "RICHIESTA_NON_VALIDA");
        // il personale senza ruolo UTENTE non ha prestiti propri
        assertErrore(operatore.get("/api/v1/me/prestiti"), 403, "ACCESSO_NEGATO");
    }

    @Test
    void unPrestitoDelPersonaleConRuoloUtenteSiTrovaTraIPropri() throws Exception {
        // un bibliotecario con il ruolo UTENTE e la tessera attiva prende un libro per sé (D-08, A-06)
        int bruno = utente("Santoro");
        jdbc.update("INSERT INTO utente_ruolo (utente_id, ruolo_id) SELECT ?, id FROM ruolo WHERE nome = 'UTENTE'", bruno);
        jdbc.update("INSERT INTO tessera (utente_id, stato, data_prima_attivazione, data_inizio_validita) "
                + "VALUES (?, 'ATTIVA', DATE_SUB(CURDATE(), INTERVAL 10 DAY), DATE_SUB(CURDATE(), INTERVAL 10 DAY))", bruno);
        assertThat(stato(presta(bruno, inv(3)))).isEqualTo(201);
        // il ruolo è scritto nel token all'accesso: serve un nuovo accesso
        ClienteHttp lui = accedutoComeDa("bruno.santoro@biblioteca.example");
        assertThat(lista(lui.get("/api/v1/me/prestiti"), "$.contenuto[*].copia.codiceInventario")).containsExactly("INV-000003");
    }
}
