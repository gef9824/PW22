package it.biblioteca.sicurezza;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.assertRichiestaNonValida;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.stato;
import static it.biblioteca.test.Risposte.verificaErrore;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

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

import it.biblioteca.sicurezza.MatriceAccessoTest.Attore;
import it.biblioteca.sicurezza.MatriceAccessoTest.Riga;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Controlli che valgono per ogni endpoint e che {@link MatriceAccessoTest} non fa (V-19, API-07, API-08, API-09), generati
 * dalla stessa tabella: CSRF mancante o errato su ogni POST e PUT; password provvisoria su ogni endpoint che non ne è
 * esente, anche per un ruolo che altrimenti sarebbe rifiutato; identificativo non numerico nel percorso; corpo non
 * leggibile; nomi dei campi del 400 per il corpo vuoto. L'attore di ogni richiesta è il primo ammesso dalla matrice (o,
 * dove serve provare la precedenza, uno non ammesso).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ControlliTrasversaliHttpTest {

    /** Nome del cognome dei dati dimostrativi per ogni attore autenticato. */
    private static final Map<Attore, String> COGNOME = new EnumMap<>(Map.of(Attore.UTENTE, "Ferrari", Attore.OPERATORE, "Marino",
            Attore.BIBLIOTECARIO, "Santoro", Attore.AMMINISTRATORE, "Moretti"));

    /** Campi che il 400 deve nominare per il corpo vuoto {@code {}}, per ogni endpoint con corpo (2.4 §2.4.2). */
    private static final Map<String, List<String>> CAMPI_DEL_CORPO_VUOTO = Map.ofEntries(
            Map.entry("EP-01", List.of("email", "password")),
            Map.entry("EP-03", List.of("passwordAttuale", "passwordNuova")),
            Map.entry("EP-05", List.of("nome", "cognome", "dataNascita", "codiceFiscale", "email", "password")),
            Map.entry("EP-08", List.of("nome", "cognome", "dataNascita", "codiceFiscale", "email")),
            Map.entry("EP-09", List.of("nome", "cognome", "dataNascita", "codiceFiscale", "email")),
            Map.entry("EP-13", List.of("email")),
            Map.entry("EP-16", List.of("nome", "cognome", "dataNascita", "codiceFiscale", "email", "ruoli")),
            Map.entry("EP-17", List.of("ruoli")),
            Map.entry("EP-24", List.of("cognome")),
            Map.entry("EP-25", List.of("nome")),
            Map.entry("EP-26", List.of("titolo", "genereId", "autoreIds")),
            Map.entry("EP-27", List.of("titolo", "genereId", "autoreIds")),
            Map.entry("EP-29", List.of("codiceInventario")),
            Map.entry("EP-32", List.of("utenteId", "codiceInventario")),
            Map.entry("EP-34", List.of("codiceInventario")),
            Map.entry("EP-40", List.of("risorsaId", "inizioFascia")),
            Map.entry("EP-45", List.of("nome", "tipo")),
            Map.entry("EP-46", List.of("nome")),
            Map.entry("EP-47", List.of("codice", "capienza")),
            Map.entry("EP-48", List.of("codice", "capienza")));

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ServizioToken servizioToken;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
    }

    // ------------------------------------------------------------------ attori

    private ClienteHttp cliente(Attore attore) throws Exception {
        if (attore == Attore.VISITATORE) {
            return new ClienteHttp(mvc).visitaPaginaPubblica();
        }
        return AccessiDiProva.come(mvc, jdbc, servizioToken, COGNOME.get(attore));
    }

    /** Il primo attore per cui la matrice dice «Sì». */
    private static Attore ammesso(Riga riga) {
        for (Attore a : Attore.values()) {
            if (riga.esiti()[a.ordinal()].equals("Sì")) {
                return a;
            }
        }
        throw new IllegalStateException(riga.id());
    }

    private static MvcResult invia(ClienteHttp c, Riga riga, String percorso, String corpo) throws Exception {
        String url = "/api/v1" + percorso;
        return switch (riga.metodo()) {
            case "GET" -> c.get(url);
            case "POST" -> corpo == null ? c.post(url) : c.post(url, corpo);
            case "PUT" -> c.put(url, corpo == null ? "{}" : corpo);
            default -> throw new IllegalStateException(riga.metodo());
        };
    }

    private static List<Riga> righe() {
        return MatriceAccessoTest.MATRICE;
    }

    // ------------------------------------------------------------------ CSRF (API-08)

    @Test
    @DisplayName("Ogni POST e ogni PUT senza il token CSRF o con un token errato dà 403 ACCESSO_NEGATO")
    void postEPutSenzaTokenCsrfValidoDanno403() throws Exception {
        List<String> provati = new ArrayList<>();
        for (Riga riga : righe()) {
            if (riga.metodo().equals("GET")) {
                continue;
            }
            Attore attore = ammesso(riga);
            MvcResult senza = invia(cliente(attore).senzaCsrf(), riga, riga.percorso(), riga.corpo());
            try {
                verificaErrore(senza, 403, "ACCESSO_NEGATO");
                verificaErrore(invia(cliente(attore).conCsrfErrato("valore-sbagliato"), riga, riga.percorso(), riga.corpo()), 403,
                        "ACCESSO_NEGATO");
            } catch (AssertionError e) {
                throw new AssertionError(riga.id() + " " + riga.metodo() + " " + riga.percorso() + " come " + attore + ": " + e.getMessage(), e);
            }
            provati.add(riga.id());
        }
        assertThat(provati).as("tutti gli endpoint POST e PUT").hasSize(30);
        assertThat(provati).contains("EP-02", "EP-42", "EP-49", "EP-50");
    }

    @Test
    void ilCsrfMancanteNonCambiaLoStatoNelDatabase() throws Exception {
        ClienteHttp admin = cliente(Attore.AMMINISTRATORE);
        int santoro = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = 'Santoro'", Integer.class);
        verificaErrore(admin.senzaCsrf().post("/api/v1/personale/" + santoro + "/disattivazione"), 403, "ACCESSO_NEGATO");
        assertThat(jdbc.queryForObject("SELECT attivo FROM utente WHERE id = ?", Boolean.class, santoro)).isTrue();
    }

    // ------------------------------------------------------------------ password provvisoria (API-09)

    @Test
    @DisplayName("Con la password provvisoria ogni endpoint non esente dà 403 CAMBIO_PASSWORD_RICHIESTO prima del controllo del ruolo")
    void passwordProvvisoriaDa403PrimaDelRuolo() throws Exception {
        int provati = 0;
        for (Riga riga : righe()) {
            if (List.of("EP-01", "EP-02", "EP-03", "EP-04").contains(riga.id())) {
                continue;
            }
            // un attore rifiutato dalla matrice, se c'è: il 403 della password precede quello del ruolo (API-07)
            Attore scelto = null;
            for (Attore a : Attore.values()) {
                if (a != Attore.VISITATORE && riga.esiti()[a.ordinal()].equals("403")) {
                    scelto = a;
                    break;
                }
            }
            if (scelto == null) {
                scelto = ammesso(riga) == Attore.VISITATORE ? Attore.UTENTE : ammesso(riga);
            }
            int id = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, COGNOME.get(scelto));
            List<NomeRuolo> ruoli = jdbc.queryForList("SELECT r.nome FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id "
                    + "WHERE ur.utente_id = ?", String.class, id).stream().map(NomeRuolo::valueOf).toList();
            ClienteHttp provvisoria = ClienteHttp.conToken(mvc, servizioToken.emetti(id, ruoli, true));
            try {
                verificaErrore(invia(provvisoria, riga, riga.percorso(), riga.corpo()), 403, "CAMBIO_PASSWORD_RICHIESTO");
            } catch (AssertionError e) {
                throw new AssertionError(riga.id() + " " + riga.metodo() + " " + riga.percorso() + " come " + scelto + ": " + e.getMessage(), e);
            }
            provati++;
        }
        assertThat(provati).isEqualTo(53);
    }

    @Test
    void conLaPasswordProvvisoriaGliEndpointEsentiFunzionano() throws Exception {
        int id = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = 'Ferrari'", Integer.class);
        ClienteHttp provvisoria = ClienteHttp.conToken(mvc, servizioToken.emetti(id, List.of(NomeRuolo.UTENTE), true));
        assertThat(stato(provvisoria.get("/api/v1/autenticazione/sessione"))).isEqualTo(200);
        assertThat(stato(provvisoria.post("/api/v1/autenticazione/uscita"))).isEqualTo(204);
    }

    // ------------------------------------------------------------------ identificativo non numerico (400 sul campo id)

    @Test
    void unIdentificativoNonNumericoNelPercorsoDa400SulCampoId() throws Exception {
        int provati = 0;
        for (Riga riga : righe()) {
            if (!riga.percorso().contains("9999") || riga.percorso().contains("?")) {
                continue;
            }
            String percorso = riga.percorso().replace("9999", "abc");
            Attore attore = ammesso(riga);
            MvcResult r = invia(cliente(attore), riga, percorso, riga.corpo());
            assertRichiestaNonValida(riga.id() + " " + riga.metodo() + " " + percorso + " come " + attore, r, "id");
            provati++;
        }
        assertThat(provati).as("endpoint con un identificativo nel percorso").isEqualTo(20);
    }

    // ------------------------------------------------------------------ corpo non leggibile e corpo vuoto

    @Test
    void ognEndpointConCorpoRispondeA400SeIlCorpoNonESeLeggibile() throws Exception {
        int provati = 0;
        for (Riga riga : righe()) {
            if (riga.corpo() == null || riga.id().equals("EP-01") || riga.metodo().equals("GET")) {
                continue;
            }
            Attore attore = ammesso(riga);
            for (String illegibile : List.of("{", "[]", "null", "non e' json", "")) {
                String percorso = riga.percorso();
                MvcResult r = invia(cliente(attore), riga, percorso, illegibile);
                assertRichiestaNonValida(riga.id() + " con il corpo «" + illegibile + "» come " + attore, r);
            }
            provati++;
        }
        assertThat(provati).as("endpoint con corpo (senza l'accesso, provato altrove)").isEqualTo(19);
    }

    @Test
    @DisplayName("Il corpo vuoto nomina tutti i campi obbligatori di ogni endpoint con corpo")
    void corpoVuotoNominaTuttiICampiObbligatori() throws Exception {
        int provati = 0;
        for (Riga riga : righe()) {
            List<String> attesi = CAMPI_DEL_CORPO_VUOTO.get(riga.id());
            if (attesi == null) {
                continue;
            }
            Attore attore = ammesso(riga);
            // nessun accesso né password provvisoria: l'ordine API-07 porta al 400 (con un id inesistente, il 400 vince sul 404)
            MvcResult r = invia(cliente(attore), riga, riga.percorso(), "{}");
            assertRichiestaNonValida(riga.id() + " con corpo vuoto come " + attore + ": " + corpo(r), r, attesi.toArray(String[]::new));
            provati++;
        }
        assertThat(provati).isEqualTo(CAMPI_DEL_CORPO_VUOTO.size());
    }

    @Test
    void unCorpoVuotoSuUnaRisorsaInesistenteDa400NonDa404() throws Exception {
        // API-07: il 400 di formato precede le verifiche del servizio (404)
        ClienteHttp admin = cliente(Attore.AMMINISTRATORE);
        ClienteHttp bibliotecario = cliente(Attore.BIBLIOTECARIO);
        ClienteHttp operatore = cliente(Attore.OPERATORE);
        assertRichiestaNonValida(operatore.put("/api/v1/utenti/99999", "{}"), "nome");
        assertRichiestaNonValida(admin.put("/api/v1/personale/99999/ruoli", "{}"), "ruoli");
        assertRichiestaNonValida(bibliotecario.put("/api/v1/titoli/99999", "{}"), "titolo");
        assertRichiestaNonValida(bibliotecario.post("/api/v1/titoli/99999/copie", "{}"), "codiceInventario");
        assertRichiestaNonValida(admin.put("/api/v1/spazi/99999", "{}"), "nome");
        assertRichiestaNonValida(admin.post("/api/v1/spazi/99999/risorse", "{}"), "codice", "capienza");
        assertRichiestaNonValida(admin.put("/api/v1/risorse/99999", "{}"), "codice", "capienza");
        // senza accesso e con un ruolo insufficiente il 401 e il 403 precedono il 400 (provato per ogni endpoint da MatriceAccessoTest)
        ClienteHttp visitatore = cliente(Attore.VISITATORE);
        assertErrore(visitatore.put("/api/v1/spazi/99999", "{}"), 401, "NON_AUTENTICATO");
        assertErrore(cliente(Attore.UTENTE).put("/api/v1/spazi/99999", "{}"), 403, "ACCESSO_NEGATO");
    }
}
