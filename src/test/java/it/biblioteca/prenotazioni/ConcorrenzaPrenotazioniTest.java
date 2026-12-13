package it.biblioteca.prenotazioni;

import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

import it.biblioteca.comune.config.ConfigurazioneTempo;
import it.biblioteca.prenotazioni.service.ChiusuraPrenotazioniJob;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V-09 per le prenotazioni (C-05): prenotazioni in conflitto sulla stessa risorsa e fascia (un solo 201, il resto 409),
 * tetto giornaliero (RB-15), check-in contro job di chiusura sulla stessa prenotazione, check-in contro check-in e contro
 * annullamento. I blocchi si prendono sempre nell'ordine utente, risorsa o prenotazione: le richieste si mettono in
 * fila e ognuna vede lo stato lasciato dalla precedente. L'indice {@code uq_prenotazione_slot} è solo l'ultima difesa:
 * il registro dei vincoli (DEBUG) prova che qui non è mai lui a fermare una richiesta.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = "logging.level.it.biblioteca.comune.controller.GestoreErrori=DEBUG")
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ConcorrenzaPrenotazioniTest {

    private static final DateTimeFormatter ISTANTE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    private static final List<String> UTENTI_VALIDI = List.of("Mancini", "Costa", "Fontana", "Ferrari", "Esposito", "Colombo");
    private static final int GIRI = 5;
    private static final int GIRI_CHECK_IN_JOB = 10;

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
    @Autowired
    private ChiusuraPrenotazioniJob job;

    private LocalDate giorno;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        jdbc.update("DELETE FROM prenotazione");
        LocalDate oggi = LocalDate.now(ConfigurazioneTempo.FUSO).plusDays(2);
        while (oggi.getDayOfWeek() == DayOfWeek.SUNDAY) {
            oggi = oggi.plusDays(1);
        }
        giorno = oggi;
        clock.fissa(giorno.minusDays(1).atTime(8, 0));
    }

    private static String iso(LocalDateTime t) {
        return t.format(ISTANTE);
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private int risorsa(String codice) {
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    private ClienteHttp come(int utenteId) {
        return AccessiDiProva.comeId(mvc, jdbc, servizioToken, utenteId);
    }

    private ClienteHttp personale(String cognome) {
        return AccessiDiProva.come(mvc, jdbc, servizioToken, cognome);
    }

    private MvcResult prenota(ClienteHttp c, String codice, LocalDateTime fascia) throws Exception {
        return c.post("/api/v1/prenotazioni", "{\"risorsaId\":" + risorsa(codice) + ",\"inizioFascia\":\"" + iso(fascia) + "\"}");
    }

    private int inserisci(int utenteId, String codice, LocalDateTime fascia) {
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) VALUES (?, ?, ?, 'CONFERMATA', NOW())",
                utenteId, risorsa(codice), fascia);
        return jdbc.queryForObject("SELECT MAX(id) FROM prenotazione", Integer.class);
    }

    private String statoDi(int id) {
        return jdbc.queryForObject("SELECT stato FROM prenotazione WHERE id = ?", String.class, id);
    }

    /** Lancia i compiti insieme (partenza simultanea) e ne raccoglie gli esiti. */
    private <T> List<T> insieme(List<Callable<T>> compiti) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(compiti.size());
        CountDownLatch via = new CountDownLatch(1);
        try {
            List<Future<T>> futuri = new ArrayList<>();
            for (Callable<T> compito : compiti) {
                futuri.add(pool.submit(() -> {
                    via.await();
                    return compito.call();
                }));
            }
            via.countDown();
            List<T> esiti = new ArrayList<>();
            for (Future<T> f : futuri) {
                esiti.add(f.get());
            }
            return esiti;
        } finally {
            pool.shutdownNow();
        }
    }

    private static int con(List<MvcResult> esiti, int codiceHttp) {
        return (int) esiti.stream().filter(r -> stato(r) == codiceHttp).count();
    }

    private static int conCodice(List<MvcResult> esiti, String codice) throws Exception {
        int n = 0;
        for (MvcResult r : esiti) {
            if (corpo(r).contains("\"codice\":\"" + codice + "\"")) {
                n++;
            }
        }
        return n;
    }

    private static String riassunto(List<MvcResult> esiti) throws Exception {
        List<String> s = new ArrayList<>();
        for (MvcResult r : esiti) {
            s.add(stato(r) + (stato(r) >= 400 ? " " + campo(r, "$.codice") : ""));
        }
        return s.toString();
    }

    // ------------------------------------------------------------------ stessa risorsa e stessa fascia

    @Test
    @DisplayName("Otto richieste simultanee sulla stessa risorsa e fascia danno un solo 201")
    void ottoRichiesteSullaStessaFasciaUnSolo201(CapturedOutput log) throws Exception {
        List<Integer> utenti = new ArrayList<>(UTENTI_VALIDI.stream().map(this::utente).toList());
        utenti.add(AccessiDiProva.creaUtenteConTessera(jdbc, "A"));
        utenti.add(AccessiDiProva.creaUtenteConTessera(jdbc, "B"));
        LocalDateTime fascia = giorno.atTime(10, 0);
        for (int giro = 0; giro < GIRI; giro++) {
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int u : utenti) {
                ClienteHttp c = come(u);
                compiti.add(() -> prenota(c, "L20", fascia));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 201)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "RISORSA_GIA_PRENOTATA")).as(r).isEqualTo(7);
            assertThat(con(esiti, 409)).as(r).isEqualTo(7);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE risorsa_id = ? AND inizio_fascia = ? AND stato = 'CONFERMATA'",
                    Integer.class, risorsa("L20"), fascia)).as(r).isEqualTo(1);
            jdbc.update("DELETE FROM prenotazione");
        }
        assertThat(log.getAll()).as("la richiesta perdente e' fermata dal controllo, non dall'indice univoco")
                .doesNotContain("Vincolo uq_prenotazione_slot");
    }

    @Test
    void l_indiceUnivocoRestaComeUltimaDifesaDiRb16() {
        LocalDateTime fascia = giorno.atTime(10, 0);
        inserisci(utente("Mancini"), "L20", fascia);
        assertThatThrownBy(() -> inserisci(utente("Costa"), "L20", fascia)).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_prenotazione_slot");
        // una annullata non occupa: la stessa risorsa e fascia si può riprenotare (RB-16)
        jdbc.update("UPDATE prenotazione SET stato = 'ANNULLATA', annullata_il = NOW()");
        inserisci(utente("Costa"), "L20", fascia);
    }

    @Test
    @DisplayName("Ventiquattro richieste su sei slot diversi danno sei prenotazioni, una per slot")
    void ventiquattroRichiesteSuSeiSlotSeiPrenotazioni(CapturedOutput log) throws Exception {
        List<Integer> utenti = UTENTI_VALIDI.stream().map(this::utente).toList();
        utenti = new ArrayList<>(utenti);
        utenti.add(AccessiDiProva.creaUtenteConTessera(jdbc, "A"));
        utenti.add(AccessiDiProva.creaUtenteConTessera(jdbc, "B"));
        String[] risorse = { "L20", "L21", "L22" };
        LocalDateTime[] fasce = { giorno.atTime(10, 0), giorno.atTime(11, 0) };
        List<Callable<MvcResult>> compiti = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            ClienteHttp c = come(utenti.get(i % utenti.size()));
            String codice = risorse[i % 3];
            LocalDateTime fascia = fasce[(i / 3) % 2];
            compiti.add(() -> prenota(c, codice, fascia));
        }
        List<MvcResult> esiti = insieme(compiti);
        String r = riassunto(esiti);
        assertThat(con(esiti, 201)).as(r).isEqualTo(6);
        assertThat(conCodice(esiti, "RISORSA_GIA_PRENOTATA")).as(r).isEqualTo(18);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione", Integer.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("SELECT COUNT(DISTINCT CONCAT(risorsa_id, '-', inizio_fascia)) FROM prenotazione", Integer.class))
                .as("una prenotazione per ogni coppia risorsa e fascia").isEqualTo(6);
        assertThat(log.getAll()).doesNotContain("Vincolo uq_prenotazione_slot");
    }

    // ------------------------------------------------------------------ RB-15

    @Test
    @DisplayName("Con tre prenotazioni nel giorno solo una delle quattro richieste simultanee diventa la quarta")
    void limiteGiornalieroConRichiesteSimultanee(CapturedOutput log) throws Exception {
        int costa = utente("Costa");
        for (int giro = 0; giro < GIRI; giro++) {
            jdbc.update("DELETE FROM prenotazione");
            for (int i = 0; i < 3; i++) {
                inserisci(costa, "L0" + (i + 1), giorno.atTime(9 + i, 0));
            }
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int i = 0; i < 4; i++) {          // quattro risorse e fasce diverse: nessun conflitto di risorsa
                ClienteHttp c = come(costa);
                String codice = "L1" + i;
                LocalDateTime fascia = giorno.atTime(13 + i, 0);
                compiti.add(() -> prenota(c, codice, fascia));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 201)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "LIMITE_PRENOTAZIONI_GIORNO")).as(r).isEqualTo(3);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE utente_id = ? AND stato <> 'ANNULLATA'", Integer.class, costa))
                    .as(r).isEqualTo(4);
        }
        assertThat(log.getAll()).doesNotContain("Vincolo ");
    }

    // ------------------------------------------------------------------ check-in contro job, stessa prenotazione

    @Test
    void checkInEJobSimultaneiSullaStessaPrenotazioneLasciano_unSoloEsito() throws Exception {
        LocalDateTime fascia = giorno.atTime(10, 0);
        int proprietario = utente("Ferrari");
        int tot = 0;
        int utilizzate = 0;
        int mancate = 0;
        clock.fissa(giorno.atTime(10, 0));
        ClienteHttp operatore = personale("Marino");
        for (int giro = 0; giro < GIRI_CHECK_IN_JOB; giro++) {
            jdbc.update("DELETE FROM prenotazione");
            List<Integer> id = new ArrayList<>();
            for (String codice : List.of("L20", "L21", "L22", "L23", "L24", "L25")) {
                id.add(inserisci(proprietario, codice, fascia));
            }
            List<Callable<Object>> compiti = new ArrayList<>();
            for (int p : id) {
                // per ogni prenotazione due richieste di check-in (ultimo istante valido) e un giro del job (primo istante scaduto)
                for (int k = 0; k < 2; k++) {
                    ClienteHttp c = ClienteHttp.conToken(mvc, operatore.cookie(ClienteHttp.COOKIE_TOKEN));
                    compiti.add(() -> {
                        clock.fissaSuQuestoThread(giorno.atTime(10, 15, 59));
                        try {
                            return c.post("/api/v1/prenotazioni/" + p + "/check-in");
                        } finally {
                            clock.ripristinaSuQuestoThread();
                        }
                    });
                }
            }
            for (int k = 0; k < 4; k++) {
                compiti.add(() -> {
                    clock.fissaSuQuestoThread(giorno.atTime(10, 16, 0));
                    try {
                        job.esegui();
                        return "job";
                    } finally {
                        clock.ripristinaSuQuestoThread();
                    }
                });
            }
            List<Object> esiti = insieme(compiti);
            for (int i = 0; i < id.size(); i++) {
                int p = id.get(i);
                MvcResult a = (MvcResult) esiti.get(2 * i);
                MvcResult b = (MvcResult) esiti.get(2 * i + 1);
                String finale = statoDi(p);
                String r = "giro " + giro + ", prenotazione " + p + ": " + finale + " " + stato(a) + "/" + stato(b);
                assertThat(finale).as(r).isIn("UTILIZZATA", "MANCATA_PRESENTAZIONE");
                int riusciti = (stato(a) == 200 ? 1 : 0) + (stato(b) == 200 ? 1 : 0);
                if (finale.equals("UTILIZZATA")) {
                    assertThat(riusciti).as(r).isEqualTo(1);
                    assertThat(conCodiceSingolo(a, b, "PRENOTAZIONE_NON_CONFERMATA")).as(r).isEqualTo(1);
                    assertThat(jdbc.queryForObject("SELECT check_in_il IS NOT NULL FROM prenotazione WHERE id = ?", Boolean.class, p)).as(r).isTrue();
                    utilizzate++;
                } else {
                    assertThat(riusciti).as(r).isZero();
                    assertThat(conCodiceSingolo(a, b, "PRENOTAZIONE_NON_CONFERMATA")).as(r).isEqualTo(2);
                    assertThat(jdbc.queryForObject("SELECT check_in_il IS NULL FROM prenotazione WHERE id = ?", Boolean.class, p)).as(r).isTrue();
                    mancate++;
                }
                tot++;
            }
        }
        assertThat(utilizzate + mancate).isEqualTo(tot);
        System.out.println("check-in contro job: " + utilizzate + " utilizzate, " + mancate + " mancate su " + tot);
    }

    private static int conCodiceSingolo(MvcResult a, MvcResult b, String codice) throws Exception {
        int n = 0;
        for (MvcResult r : List.of(a, b)) {
            if (corpo(r).contains("\"codice\":\"" + codice + "\"")) {
                n++;
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ check-in contro check-in, annullamento contro check-in

    @Test
    void seiCheckInSimultaneiSullaStessaPrenotazioneNeAccettanoUno() throws Exception {
        LocalDateTime fascia = giorno.atTime(10, 0);
        clock.fissa(giorno.atTime(10, 5));
        ClienteHttp operatore = personale("Marino");
        for (int giro = 0; giro < GIRI; giro++) {
            jdbc.update("DELETE FROM prenotazione");
            int p = inserisci(utente("Ferrari"), "L20", fascia);
            List<Callable<MvcResult>> compiti = new ArrayList<>();
            for (int i = 0; i < 6; i++) {
                ClienteHttp c = ClienteHttp.conToken(mvc, operatore.cookie(ClienteHttp.COOKIE_TOKEN));
                compiti.add(() -> c.post("/api/v1/prenotazioni/" + p + "/check-in"));
            }
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti);
            assertThat(con(esiti, 200)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "PRENOTAZIONE_NON_CONFERMATA")).as(r).isEqualTo(5);
            assertThat(statoDi(p)).isEqualTo("UTILIZZATA");
        }
    }

    @Test
    @DisplayName("Annullamento e check-in simultanei sulla stessa prenotazione: ne viene accettato uno")
    void annullamentoECheckInSimultaneiNeAccettanoUno() throws Exception {
        LocalDateTime fascia = giorno.atTime(10, 0);
        int proprietario = utente("Ferrari");
        clock.fissa(giorno.atTime(8, 0));
        ClienteHttp utenteLoggato = come(proprietario);
        clock.fissa(giorno.atTime(10, 0));
        ClienteHttp operatore = personale("Marino");
        for (int giro = 0; giro < GIRI; giro++) {
            jdbc.update("DELETE FROM prenotazione");
            int p = inserisci(proprietario, "L20", fascia);
            ClienteHttp daAnnullare = ClienteHttp.conToken(mvc, utenteLoggato.cookie(ClienteHttp.COOKIE_TOKEN));
            ClienteHttp daRegistrare = ClienteHttp.conToken(mvc, operatore.cookie(ClienteHttp.COOKIE_TOKEN));
            List<Callable<MvcResult>> compiti = List.of(
                    () -> {
                        clock.fissaSuQuestoThread(giorno.atTime(8, 0, 30));      // ammesso: prima delle 8:01
                        try {
                            return daAnnullare.post("/api/v1/prenotazioni/" + p + "/annullamento");
                        } finally {
                            clock.ripristinaSuQuestoThread();
                        }
                    },
                    () -> {
                        clock.fissaSuQuestoThread(giorno.atTime(10, 5));        // ammesso: nella finestra di check-in
                        try {
                            return daRegistrare.post("/api/v1/prenotazioni/" + p + "/check-in");
                        } finally {
                            clock.ripristinaSuQuestoThread();
                        }
                    });
            List<MvcResult> esiti = insieme(compiti);
            String r = "giro " + giro + ": " + riassunto(esiti) + " -> " + statoDi(p);
            assertThat(con(esiti, 200)).as(r).isEqualTo(1);
            assertThat(conCodice(esiti, "PRENOTAZIONE_NON_CONFERMATA")).as(r).isEqualTo(1);
            assertThat(statoDi(p)).as(r).isIn("ANNULLATA", "UTILIZZATA");
            assertThat(stato(esiti.get(0)) == 200).as(r).isEqualTo(statoDi(p).equals("ANNULLATA"));
        }
    }

    @Test
    @DisplayName("Il check-in dopo la chiusura del job trova una prenotazione non più confermata")
    void checkInDopoLaChiusuraDelJobRifiutato() throws Exception {
        LocalDateTime fascia = giorno.atTime(10, 0);
        clock.fissa(giorno.atTime(10, 20));
        ClienteHttp operatore = personale("Marino");
        int p = inserisci(utente("Ferrari"), "L20", fascia);
        job.esegui();
        clock.fissa(giorno.atTime(10, 15, 59));    // anche se l'orologio tornasse indietro lo stato resta chiuso
        MvcResult r = operatore.post("/api/v1/prenotazioni/" + p + "/check-in");
        assertThat(stato(r)).isEqualTo(409);
        assertThat(campo(r, "$.codice")).isEqualTo("PRENOTAZIONE_NON_CONFERMATA");
        assertThat(statoDi(p)).isEqualTo("MANCATA_PRESENTAZIONE");
    }
}
