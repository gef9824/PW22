package it.biblioteca.prestiti;

import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * RB-07 (una copia, un solo prestito aperto), RB-08 (al massimo 5 prestiti aperti) e prestito contro ritiro con
 * richieste simultanee (C-05, V-09). Prestito, restituzione e ritiro prendono i blocchi sempre nell'ordine utente,
 * copia, prestito: le richieste si mettono in fila e nessuna passa i controlli sulla base di uno stato superato.
 * Il registro dei vincoli (DEBUG) prova che l'indice {@code uq_prestito_copia_aperto} non è il meccanismo che ferma
 * la seconda richiesta: è solo l'ultima difesa.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "logging.level.it.biblioteca.comune.controller.GestoreErrori=DEBUG")
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ConcorrenzaPrestitiTest {

    private static final List<Integer> COPIE_LIBERE = List.of(3, 5, 6, 8, 10, 11, 12, 14);
    private static final List<String> UTENTI_VALIDI = List.of("Mancini", "Costa", "Fontana", "Ferrari", "Esposito", "Colombo");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    private ClienteHttp operatore;
    private ClienteHttp bibliotecario;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        operatore = new ClienteHttp(mvc);
        assertThat(stato(operatore.accedi("gloria.marino@biblioteca.example", "PasswordDemo1"))).isEqualTo(200);
        bibliotecario = new ClienteHttp(mvc);
        assertThat(stato(bibliotecario.accedi("bruno.santoro@biblioteca.example", "PasswordDemo1"))).isEqualTo(200);
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private static String inv(int n) {
        return "INV-" + String.format("%06d", n);
    }

    private int idCopia(int n) {
        return jdbc.queryForObject("SELECT id FROM copia WHERE codice_inventario = ?", Integer.class, inv(n));
    }

    /** Un cliente con i cookie dell'operatore: ogni richiesta parallela ha il suo "browser". */
    private ClienteHttp copiaDelCliente() {
        return copiaDi(operatore);
    }

    /** Come sopra con i cookie del bibliotecario (il ritiro di una copia è una funzione sua, EP-30). */
    private ClienteHttp copiaDelBibliotecario() {
        return copiaDi(bibliotecario);
    }

    private ClienteHttp copiaDi(ClienteHttp sorgente) {
        ClienteHttp c = new ClienteHttp(mvc);
        c.impostaCookie(ClienteHttp.COOKIE_TOKEN, sorgente.cookie(ClienteHttp.COOKIE_TOKEN));
        c.impostaCookie(ClienteHttp.COOKIE_XSRF, sorgente.cookie(ClienteHttp.COOKIE_XSRF));
        return c;
    }

    private MvcResult presta(ClienteHttp c, int utenteId, int copia) throws Exception {
        return c.post("/api/v1/prestiti", "{\"utenteId\":" + utenteId + ",\"codiceInventario\":\"" + inv(copia) + "\"}");
    }

    private MvcResult restituisci(ClienteHttp c, int copia) throws Exception {
        return c.post("/api/v1/prestiti/restituzioni", "{\"codiceInventario\":\"" + inv(copia) + "\"}");
    }

    /** Lancia i compiti insieme (partenza simultanea) e ne raccoglie gli esiti. */
    private List<MvcResult> insieme(List<Callable<MvcResult>> compiti) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(compiti.size());
        CountDownLatch via = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> futuri = new ArrayList<>();
            for (Callable<MvcResult> compito : compiti) {
                futuri.add(pool.submit(() -> {
                    via.await();
                    return compito.call();
                }));
            }
            via.countDown();
            List<MvcResult> esiti = new ArrayList<>();
            for (Future<MvcResult> f : futuri) {
                esiti.add(f.get());
            }
            return esiti;
        } finally {
            pool.shutdownNow();
        }
    }

    private static String riassunto(List<MvcResult> esiti) throws Exception {
        List<String> s = new ArrayList<>();
        for (MvcResult r : esiti) {
            String codice = corpo(r).contains("\"codice\"") ? campo(r, "$.codice") : "";
            s.add(stato(r) + (codice.isEmpty() ? "" : " " + codice));
        }
        return s.toString();
    }

    private static long con(List<MvcResult> esiti, int stato) {
        return esiti.stream().filter(r -> stato(r) == stato).count();
    }

    private static long conCodice(List<MvcResult> esiti, String codice) throws Exception {
        long n = 0;
        for (MvcResult r : esiti) {
            if (corpo(r).contains("\"codice\":\"" + codice + "\"")) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ RB-07

    @Test
    void seiRichiesteSimultaneeSullaStessaCopiaDannoUnSoloPrestito(CapturedOutput log) throws Exception {
        List<Integer> utenti = UTENTI_VALIDI.stream().map(this::utente).toList();
        int copia = 3;
        for (int giro = 0; giro < 5; giro++) {
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int utente : utenti) {
                ClienteHttp c = copiaDelCliente();
                compiti.add(() -> presta(c, utente, copia));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 201)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "COPIA_GIA_IN_PRESTITO")).as(r).isEqualTo(5);
            assertThat(con(esiti, 409)).as(r).isEqualTo(5);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prestito WHERE copia_id = ? AND data_restituzione IS NULL",
                    Integer.class, idCopia(copia))).as(r).isEqualTo(1);
            assertThat(stato(restituisci(operatore, copia))).as("restituzione di fine giro").isEqualTo(200);
        }
        assertThat(log.getAll()).as("la seconda richiesta e' fermata dal controllo, non dall'indice univoco")
                .doesNotContain("Vincolo uq_prestito_copia_aperto");
    }

    @Test
    void l_indiceUnivocoRestaComeUltimaDifesaDiRb07() {
        int copia = idCopia(3);
        int a = utente("Mancini");
        int b = utente("Costa");
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, CURDATE())", a, copia);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, CURDATE())", b, copia))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_prestito_copia_aperto");
        // dopo la restituzione la stessa copia può avere un nuovo prestito
        jdbc.update("UPDATE prestito SET data_restituzione = CURDATE() WHERE copia_id = ?", copia);
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, CURDATE())", b, copia);
    }

    // ------------------------------------------------------------------ RB-08

    @Test
    @DisplayName("Con quattro prestiti aperti solo una delle richieste simultanee diventa il quinto")
    void limitePrestitiConRichiesteSimultanee(CapturedOutput log) throws Exception {
        int costa = utente("Costa");
        for (int giro = 0; giro < 3; giro++) {
            jdbc.update("DELETE FROM prestito WHERE utente_id = ? AND data_restituzione IS NULL", costa);
            for (int i = 0; i < 4; i++) {
                jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, CURDATE())", costa, idCopia(COPIE_LIBERE.get(i)));
            }
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int i = 4; i < 8; i++) { // quattro copie diverse
                ClienteHttp c = copiaDelCliente();
                int copia = COPIE_LIBERE.get(i);
                compiti.add(() -> presta(c, costa, copia));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 201)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "LIMITE_PRESTITI_RAGGIUNTO")).as(r).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prestito WHERE utente_id = ? AND data_restituzione IS NULL",
                    Integer.class, costa)).as(r).isEqualTo(5);
        }
        assertThat(log.getAll()).doesNotContain("Vincolo uq_prestito_copia_aperto");
    }

    @Test
    void daZeroOttoRichiesteSimultaneeDannoEsattamenteCinquePrestiti() throws Exception {
        int costa = utente("Costa");
        for (int giro = 0; giro < 3; giro++) {
            jdbc.update("DELETE FROM prestito WHERE utente_id = ? AND data_restituzione IS NULL", costa);
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int copia : COPIE_LIBERE) {
                ClienteHttp c = copiaDelCliente();
                compiti.add(() -> presta(c, costa, copia));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 201)).as(r).isEqualTo(5);
            assertThat(conCodice(esiti, "LIMITE_PRESTITI_RAGGIUNTO")).as(r).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prestito WHERE utente_id = ? AND data_restituzione IS NULL",
                    Integer.class, costa)).as(r).isEqualTo(5);
        }
    }

    // ------------------------------------------------------------------ prestito contro ritiro (C-09)

    @Test
    void unPrestitoEUnRitiroSimultaneiSullaStessaCopiaNonSiSommanoMai() throws Exception {
        int mancini = utente("Mancini");
        int copia = 3;
        int id = idCopia(copia);
        int prestitoVince = 0;
        int ritiroVince = 0;
        // sfasamenti tra le due richieste in millisecondi: positivo = il ritiro parte dopo, negativo = parte dopo il prestito
        int[] sfasamenti = { 0, 5, -5, 10, -10, 20, -20, 40, -40, 80, -80 };
        for (int giro = 0; giro < 33; giro++) {
            int sfasamento = sfasamenti[giro % sfasamenti.length];
            jdbc.update("DELETE FROM prestito WHERE copia_id = ?", id);
            jdbc.update("UPDATE copia SET ritirata = FALSE WHERE id = ?", id);
            ClienteHttp c1 = copiaDelCliente();
            ClienteHttp c2 = copiaDelBibliotecario();
            List<MvcResult> esiti = insieme(List.of(
                    () -> {
                        if (sfasamento < 0) {
                            Thread.sleep(-sfasamento);
                        }
                        return presta(c1, mancini, copia);
                    },
                    () -> {
                        if (sfasamento > 0) {
                            Thread.sleep(sfasamento);
                        }
                        return c2.post("/api/v1/copie/" + id + "/ritiro");
                    }));
            String r = "giro " + giro + ": " + riassunto(esiti);
            int statoPrestito = stato(esiti.get(0));
            int statoRitiro = stato(esiti.get(1));
            boolean ritirata = jdbc.queryForObject("SELECT ritirata FROM copia WHERE id = ?", Boolean.class, id);
            int prestitiAperti = jdbc.queryForObject("SELECT COUNT(*) FROM prestito WHERE copia_id = ? AND data_restituzione IS NULL",
                    Integer.class, id);
            assertThat(ritirata && prestitiAperti > 0).as("copia ritirata con un prestito aperto: " + r).isFalse();
            if (statoPrestito == 201) {
                prestitoVince++;
                assertThat(statoRitiro).as(r).isEqualTo(409);
                assertThat(campo(esiti.get(1), "$.codice")).as(r).isEqualTo("COPIA_CON_PRESTITO_APERTO");
                assertThat(ritirata).as(r).isFalse();
            } else {
                ritiroVince++;
                assertThat(statoPrestito).as(r).isEqualTo(409);
                assertThat(campo(esiti.get(0), "$.codice")).as(r).isEqualTo("COPIA_RITIRATA");
                assertThat(statoRitiro).as(r).isEqualTo(200);
                assertThat(ritirata).as(r).isTrue();
            }
        }
        System.out.printf("prestito contro ritiro: vince il prestito %d volte, il ritiro %d volte%n", prestitoVince, ritiroVince);
        assertThat(prestitoVince).as("la prova deve esercitare anche l'ordine in cui il prestito arriva per primo").isGreaterThan(0);
        assertThat(ritiroVince).as("e quello in cui arriva per primo il ritiro").isGreaterThan(0);
    }

    // ------------------------------------------------------------------ restituzione

    @Test
    void seiRestituzioniSimultaneeDelloStessoPrestitoNeChiudonoUno() throws Exception {
        int mancini = utente("Mancini");
        for (int giro = 0; giro < 3; giro++) {
            assertThat(stato(presta(operatore, mancini, 3))).isEqualTo(201);
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                ClienteHttp c = copiaDelCliente();
                compiti.add(() -> restituisci(c, 3));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 200)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "NESSUN_PRESTITO_APERTO")).as(r).isEqualTo(5);
        }
    }

    private static boolean operazioneDiRitiro(int t, int fase) {
        return (t * 5 + fase * 3) % 5 == 4;
    }

    // ------------------------------------------------------------------ mix di operazioni: niente blocchi reciproci

    @Test
    @DisplayName("Prestiti, restituzioni e ritiri simultanei non danno blocchi reciproci né stati incoerenti")
    void prestitiRestituzioniERitiriSimultaneiCoerenti() throws Exception {
        List<Integer> utenti = UTENTI_VALIDI.stream().map(this::utente).toList();
        int fasi = 12;
        int thread = 8;
        List<MvcResult> tutti = new ArrayList<>();
        for (int fase = 0; fase < fasi; fase++) {
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int t = 0; t < thread; t++) {
                ClienteHttp c = operazioneDiRitiro(t, fase) ? copiaDelBibliotecario() : copiaDelCliente();
                int operazione = (t * 5 + fase * 3) % 5;
                int copia = COPIE_LIBERE.get((t * 3 + fase * 2) % 4); // solo 4 copie: molta contesa
                int utente = utenti.get((t + fase) % utenti.size());
                compiti.add(switch (operazione) {
                    case 0, 1, 2 -> () -> presta(c, utente, copia);
                    case 3 -> () -> restituisci(c, copia);
                    default -> () -> c.post("/api/v1/copie/" + idCopia(copia) + "/ritiro");
                });
            }
            tutti.addAll(insieme(compiti));
        }
        String stati = tutti.stream().map(r -> String.valueOf(stato(r))).collect(Collectors.groupingBy(s -> s, Collectors.counting())).toString();
        for (MvcResult r : tutti) {
            assertThat(stato(r)).as("nessun errore del server (blocchi reciproci o altro): " + stati + " - " + corpo(r))
                    .isIn(200, 201, 404, 409);
        }
        assertThat(tutti.stream().filter(r -> stato(r) == 201).count()).as("qualche prestito riesce: " + stati).isGreaterThan(0);
        // invarianti: una copia ha al più un prestito aperto; un utente al più 5; nessuna copia ritirata ha un prestito aperto
        assertThat(jdbc.queryForObject("SELECT COALESCE(MAX(n), 0) FROM (SELECT COUNT(*) n FROM prestito WHERE data_restituzione IS NULL "
                + "GROUP BY copia_id) x", Integer.class)).isLessThanOrEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COALESCE(MAX(n), 0) FROM (SELECT COUNT(*) n FROM prestito WHERE data_restituzione IS NULL "
                + "GROUP BY utente_id) x", Integer.class)).isLessThanOrEqualTo(5);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prestito p JOIN copia c ON c.id = p.copia_id "
                + "WHERE p.data_restituzione IS NULL AND c.ritirata AND c.id IN (SELECT id FROM copia WHERE codice_inventario IN "
                + "('INV-000003','INV-000005','INV-000006','INV-000008'))", Integer.class)).isZero();
        System.out.println("mix di operazioni simultanee: " + stati);
    }
}
