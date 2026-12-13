package it.biblioteca.prenotazioni;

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
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * EP-37…EP-44 sui dati dimostrativi con l'orologio fissato: disponibilità (Q-08), ordine dei controlli di SD-3 (RB-13,
 * RB-14, RB-15, RB-16), annullamento (RB-17, 08:00:59 / 08:01:00) e check-in (RB-19, hh:00:00 / hh:15:59 / hh:16:00).
 *
 * <p>I giorni sono relativi a oggi: {@code G0} è oggi (o domani se oggi è domenica), {@code g(n)} l'n-esimo giorno di
 * apertura dopo {@code G0}. Il giorno {@code g(3)} è libero da prenotazioni dei dati dimostrativi, che occupano i primi due
 * giorni di apertura dopo oggi (Mancini ha 4 prenotazioni non annullate e una annullata nel primo).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class PrenotazioniHttpTest {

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

    private static LocalDate giornoAperto(LocalDate d) {
        return d.getDayOfWeek() == DayOfWeek.SUNDAY ? d.plusDays(1) : d;
    }

    /** L'n-esimo giorno di apertura dopo G0 (n = 0 è G0). */
    private static LocalDate g(int n) {
        LocalDate d = G0;
        for (int i = 0; i < n; i++) {
            d = giornoAperto(d.plusDays(1));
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

    private int risorsa(String codice) {
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    private int spazio(String tipo) {
        return jdbc.queryForObject("SELECT id FROM spazio WHERE tipo = ?", Integer.class, tipo);
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private MvcResult prenota(ClienteHttp c, String codiceRisorsa, LocalDateTime inizio) throws Exception {
        return c.post("/api/v1/prenotazioni", "{\"risorsaId\":" + risorsa(codiceRisorsa) + ",\"inizioFascia\":\"" + iso(inizio) + "\"}");
    }

    private int inserisci(String cognome, String codiceRisorsa, LocalDateTime inizio, String stato) {
        String annullata = stato.equals("ANNULLATA") ? "NOW()" : "NULL";
        String checkIn = stato.equals("UTILIZZATA") ? "NOW()" : "NULL";
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il, check_in_il) "
                + "VALUES (?, ?, ?, ?, NOW(), " + annullata + ", " + checkIn + ")", utente(cognome), risorsa(codiceRisorsa), inizio, stato);
        return jdbc.queryForObject("SELECT MAX(id) FROM prenotazione", Integer.class);
    }

    private String statoDi(int id) {
        return jdbc.queryForObject("SELECT stato FROM prenotazione WHERE id = ?", String.class, id);
    }

    // ------------------------------------------------------------------ EP-37, EP-38

    @Test
    void gliSpaziConLeLoroRisorse() throws Exception {
        MvcResult r = new ClienteHttp(mvc).get("/api/v1/spazi");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(lista(r, "$[*].tipo")).containsExactly("SALA_LETTURA", "SALA_STUDIO", "SALA_GRUPPI");
        assertThat(lista(r, "$[0].risorse")).hasSize(40);
        assertThat(lista(r, "$[1].risorse")).hasSize(20);
        assertThat(lista(r, "$[2].risorse")).hasSize(1);
        assertThat(campo(r, "$[2].risorse[0].codice")).isEqualTo("G01");
        assertThat(campo(r, "$[2].risorse[0].capienza")).isEqualTo("12");
        assertThat(campo(r, "$[0].risorse[0].codice")).isEqualTo("L01");
        assertThat(campo(r, "$[0].risorse[39].attiva")).as("L40 e' chiuso per manutenzione").isEqualTo("false");
    }

    @Test
    void leFasceDelGiornoConLeRisorseLibere() throws Exception {
        LocalDate giorno = g(3);
        ClienteHttp visitatore = new ClienteHttp(mvc);
        String url = "/api/v1/disponibilita/fasce?spazioId=" + spazio("SALA_LETTURA") + "&data=" + giorno;
        MvcResult r = visitatore.get(url);
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.data")).isEqualTo(giorno.toString());
        assertThat(campo(r, "$.aperto")).isEqualTo("true");
        assertThat(lista(r, "$.fasce")).hasSize(10);
        assertThat(campo(r, "$.fasce[0].inizioFascia")).isEqualTo(iso(giorno.atTime(9, 0)));
        assertThat(campo(r, "$.fasce[9].inizioFascia")).isEqualTo(iso(giorno.atTime(18, 0)));
        assertThat(lista(r, "$.fasce[*].risorseLibere")).as("40 posti, uno chiuso").containsOnly(39);
        assertThat(lista(r, "$.fasce[*].prenotabile")).containsOnly(true);

        // una prenotazione toglie un posto da quella fascia e da nessun'altra, e non dagli altri spazi
        assertThat(stato(prenota(come("Ferrari"), "L20", giorno.atTime(10, 0)))).isEqualTo(201);
        MvcResult dopo = visitatore.get(url);
        assertThat(lista(dopo, "$.fasce[*].risorseLibere")).containsExactly(39, 38, 39, 39, 39, 39, 39, 39, 39, 39);
        assertThat(lista(visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + spazio("SALA_STUDIO") + "&data=" + giorno),
                "$.fasce[*].risorseLibere")).containsOnly(20);
        // una risorsa chiusa non conta: chiuderne un'altra libera la fascia di un posto in meno
        jdbc.update("UPDATE risorsa SET attiva = FALSE WHERE codice = 'L21'");
        assertThat(lista(visitatore.get(url), "$.fasce[*].risorseLibere")).containsExactly(38, 37, 38, 38, 38, 38, 38, 38, 38, 38);
    }

    @Test
    void ladomenicaESempreChiusa() throws Exception {
        LocalDate domenica = G0;
        while (domenica.getDayOfWeek() != DayOfWeek.SUNDAY) {
            domenica = domenica.plusDays(1);
        }
        MvcResult r = new ClienteHttp(mvc).get("/api/v1/disponibilita/fasce?spazioId=" + spazio("SALA_LETTURA") + "&data=" + domenica);
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.aperto")).isEqualTo("false");
        assertThat(lista(r, "$.fasce")).isEmpty();
    }

    @Test
    void prenotabileDipendeDallOraDallaFinestraDiSetteGiorni() throws Exception {
        ClienteHttp visitatore = new ClienteHttp(mvc);
        int lettura = spazio("SALA_LETTURA");
        clock.fissa(G0.atTime(10, 30));
        MvcResult oggi = visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=" + G0);
        assertThat(lista(oggi, "$.fasce[*].prenotabile")).as("9:00 e 10:00 gia' iniziate, dalle 11:00 si").containsExactly(
                false, false, true, true, true, true, true, true, true, true);
        LocalDate ultimo = G0.plusDays(7);
        assertThat(lista(visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=" + ultimo), "$.fasce[*].prenotabile"))
                .as("giorno 7").containsOnly(true);
        LocalDate oltre = giornoAperto(ultimo.plusDays(1));
        MvcResult fuori = visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=" + oltre);
        assertThat(lista(fuori, "$.fasce[*].prenotabile")).as("giorno 8: si mostrano, non prenotabili").containsOnly(false);
        assertThat(lista(fuori, "$.fasce")).hasSize(10);
        // un giorno di apertura passato (la domenica la sala è chiusa e non ha fasce) è tutto non prenotabile
        assertThat(lista(visitatore.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=" + giornoAperto(G0.minusDays(2))),
                "$.fasce[*].prenotabile")).containsOnly(false);
    }

    @Test
    void laDisponibilitaHaIsuoiErroriDiFormatoEDiSpazio() throws Exception {
        ClienteHttp v = new ClienteHttp(mvc);
        int lettura = spazio("SALA_LETTURA");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=999&data=" + G0), 404, "SPAZIO_NON_TROVATO");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=500&data=" + G0), 404, "SPAZIO_NON_TROVATO");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=" + lettura), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(v.get("/api/v1/disponibilita/fasce?data=" + G0), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=12/11/2026"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=" + lettura + "&data=2026-02-30"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(v.get("/api/v1/disponibilita/fasce?spazioId=0&data=" + G0), 400, "RICHIESTA_NON_VALIDA");
    }

    // ------------------------------------------------------------------ EP-39 e la Smart Query (Q-08)

    @Test
    void leRisorseLiberePerCodiceEsclusaLaChiusaELOccupata() throws Exception {
        LocalDateTime fascia = g(3).atTime(11, 0);
        ClienteHttp v = new ClienteHttp(mvc);
        String url = "/api/v1/disponibilita/risorse?spazioId=" + spazio("SALA_LETTURA") + "&inizioFascia=" + iso(fascia);
        MvcResult tutte = v.get(url);
        assertThat(lista(tutte, "$")).hasSize(39);
        assertThat(campo(tutte, "$[0].codice")).isEqualTo("L01");
        assertThat(campo(tutte, "$[0].capienza")).isEqualTo("1");
        assertThat(lista(tutte, "$[*].codice")).doesNotContain("L40").isSorted();
        assertThat(stato(prenota(come("Ferrari"), "L05", fascia))).isEqualTo(201);
        assertThat(lista(v.get(url), "$[*].codice")).hasSize(38).doesNotContain("L05");
        assertThat(lista(v.get("/api/v1/disponibilita/risorse?spazioId=" + spazio("SALA_GRUPPI") + "&inizioFascia=" + iso(fascia)), "$[*].codice"))
                .containsExactly("G01");
    }

    @Test
    void unaConfermataNonChiusaDalJobLiberaLaRisorsaDalleHhSedici() throws Exception {
        LocalDateTime fascia = G0.atTime(10, 0);
        inserisci("Ferrari", "L20", fascia, "CONFERMATA");
        inserisci("Costa", "L21", fascia, "UTILIZZATA");
        inserisci("Fontana", "L22", fascia, "ANNULLATA");
        ClienteHttp v = new ClienteHttp(mvc);
        String url = "/api/v1/disponibilita/risorse?spazioId=" + spazio("SALA_LETTURA") + "&inizioFascia=" + iso(fascia);

        clock.fissa(G0.atTime(10, 15, 59));
        List<String> alle1015 = lista(v.get(url), "$[*].codice");
        assertThat(alle1015).as("hh:15:59: la confermata occupa ancora").doesNotContain("L20", "L21").contains("L22");

        clock.fissa(G0.atTime(10, 16, 0));
        List<String> alle1016 = lista(v.get(url), "$[*].codice");
        assertThat(alle1016).as("hh:16:00: la confermata e' scaduta, anche se il job non e' passato").contains("L20", "L22")
                .as("l'utilizzata occupa sempre").doesNotContain("L21");
        assertThat(jdbc.queryForObject("SELECT stato FROM prenotazione WHERE inizio_fascia = ? AND risorsa_id = ?", String.class, fascia,
                risorsa("L20"))).as("il job non e' girato: la riga e' ancora confermata").isEqualTo("CONFERMATA");

        // anche il conteggio per fascia (EP-38) segue la stessa regola
        MvcResult fasce = v.get("/api/v1/disponibilita/fasce?spazioId=" + spazio("SALA_LETTURA") + "&data=" + G0);
        assertThat(campo(fasce, "$.fasce[1].risorseLibere")).as("fascia delle 10:00: solo L21 occupa").isEqualTo("38");
    }

    @Test
    @DisplayName("Le risorse libere rifiutano una fascia non valida dopo aver controllato lo spazio")
    void risorseLibereControllanoLoSpazioPrimaDellaFascia() throws Exception {
        ClienteHttp v = new ClienteHttp(mvc);
        int lettura = spazio("SALA_LETTURA");
        LocalDate domenica = G0;
        while (domenica.getDayOfWeek() != DayOfWeek.SUNDAY) {
            domenica = domenica.plusDays(1);
        }
        for (LocalDateTime sbagliata : List.of(g(3).atTime(19, 0), g(3).atTime(8, 0), g(3).atTime(10, 30), g(3).atTime(10, 0, 1),
                domenica.atTime(10, 0))) {
            assertErrore(v.get("/api/v1/disponibilita/risorse?spazioId=" + lettura + "&inizioFascia=" + iso(sbagliata)), 409, "FASCIA_NON_VALIDA");
        }
        assertErrore(v.get("/api/v1/disponibilita/risorse?spazioId=999&inizioFascia=" + iso(g(3).atTime(19, 0))), 404, "SPAZIO_NON_TROVATO");
        assertErrore(v.get("/api/v1/disponibilita/risorse?spazioId=" + lettura + "&inizioFascia=ieri"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(v.get("/api/v1/disponibilita/risorse?spazioId=" + lettura), 400, "RICHIESTA_NON_VALIDA");
    }

    // ------------------------------------------------------------------ EP-40

    @Test
    void ilPrimoPrenotaEOttieneLaConferma() throws Exception {
        LocalDateTime fascia = g(3).atTime(10, 0);
        MvcResult r = prenota(come("Ferrari"), "L20", fascia);
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        assertThat(campo(r, "$.stato")).isEqualTo("CONFERMATA");
        assertThat(campo(r, "$.inizioFascia")).isEqualTo(iso(fascia));
        assertThat(campo(r, "$.creataIl")).isEqualTo(iso(G0.atTime(8, 0)));
        assertThat(campo(r, "$.annullataIl")).isEqualTo("null");
        assertThat(campo(r, "$.checkInIl")).isEqualTo("null");
        assertThat(campo(r, "$.annullabile")).isEqualTo("true");
        assertThat(campo(r, "$.limiteAnnullamento")).isEqualTo(iso(g(3).atTime(8, 1, 0)));
        assertThat(campo(r, "$.risorsa.codice")).isEqualTo("L20");
        assertThat(campo(r, "$.risorsa.spazio.tipo")).isEqualTo("SALA_LETTURA");
        assertThat(corpo(r)).contains("\"utente\":null");
        assertThat(r.getResponse().getHeader("Location")).startsWith("/api/v1/me/prenotazioni?da=" + g(3));
        // la sala per gruppi si prenota per intero
        assertThat(stato(prenota(come("Costa"), "G01", g(3).atTime(14, 0)))).isEqualTo(201);
    }

    @Test
    void gliErroriDiPrenotazioneSeguonoLOrdineDiSd3() throws Exception {
        ClienteHttp ferrari = come("Ferrari");
        ClienteHttp gallo = come("Gallo");                    // tessera scaduta
        LocalDateTime buona = g(3).atTime(10, 0);
        // 3: fascia non valida, prima di ogni altro controllo
        assertErrore(prenota(gallo, "L40", g(3).atTime(19, 0)), 409, "FASCIA_NON_VALIDA");
        assertErrore(ferrari.post("/api/v1/prenotazioni", "{\"risorsaId\":30001,\"inizioFascia\":\"" + iso(g(3).atTime(10, 30)) + "\"}"), 409,
                "FASCIA_NON_VALIDA");
        // 4: fascia già iniziata, oppure oltre la finestra
        assertErrore(prenota(gallo, "L40", G0.atTime(7, 0)), 409, "FASCIA_NON_VALIDA"); // 7:00 non è una fascia
        LocalDateTime iniziata = G0.atTime(9, 0);
        clock.fissa(G0.atTime(9, 30));
        assertErrore(prenota(gallo, "L40", iniziata), 409, "FASCIA_GIA_INIZIATA");
        clock.fissa(G0.atTime(8, 0));
        LocalDate oltre = giornoAperto(G0.plusDays(8));
        assertErrore(prenota(gallo, "L40", oltre.atTime(10, 0)), 409, "FASCIA_OLTRE_FINESTRA");
        // 6: risorsa inesistente o chiusa, prima della tessera
        assertErrore(ferrari.post("/api/v1/prenotazioni", "{\"risorsaId\":30000,\"inizioFascia\":\"" + iso(buona) + "\"}"), 404, "RISORSA_NON_TROVATA");
        assertErrore(prenota(gallo, "L40", buona), 409, "RISORSA_NON_ATTIVA");
        // 7: tessera
        MvcResult scaduta = prenota(gallo, "L20", buona);
        assertErrore(scaduta, 409, "TESSERA_NON_VALIDA");
        assertThat(campo(scaduta, "$.messaggio")).startsWith("Tessera scaduta il ");
        // 8: tetto del giorno (Mancini ha 4 prenotazioni non annullate nel primo giorno di apertura): prima del conflitto sulla risorsa
        LocalDate primo = giornoAperto(REALE.plusDays(1));
        clock.fissa(REALE.atTime(8, 0));
        assertErrore(prenota(come("Mancini"), "L02", primo.atTime(16, 0)), 409, "LIMITE_PRENOTAZIONI_GIORNO");
        assertErrore(prenota(come("Mancini"), "L01", primo.atTime(9, 0)), 409, "LIMITE_PRENOTAZIONI_GIORNO");
        // 9: risorsa già prenotata
        assertThat(stato(prenota(ferrari, "L20", buona))).isEqualTo(201);
        assertErrore(prenota(come("Costa"), "L20", buona), 409, "RISORSA_GIA_PRENOTATA");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE risorsa_id = ? AND inizio_fascia = ?", Integer.class,
                risorsa("L20"), buona)).isEqualTo(1);
    }

    @Test
    void unaFasciaCheInizianelProssimoSecondoSiPrenotaQuellaCheE_cominciataNo() throws Exception {
        LocalDateTime fascia = G0.atTime(10, 0);
        clock.fissa(G0.atTime(9, 59, 59));
        assertThat(stato(prenota(come("Ferrari"), "L20", fascia))).as("un secondo prima dell'inizio").isEqualTo(201);
        clock.fissa(G0.atTime(10, 0, 0));
        assertErrore(prenota(come("Costa"), "L21", fascia), 409, "FASCIA_GIA_INIZIATA");
    }

    @Test
    void siPrenotaFinoAlGiornoSetteNonAlOtto() throws Exception {
        LocalDate settimo = G0.plusDays(7);
        assertThat(stato(prenota(come("Ferrari"), "L20", settimo.atTime(18, 0)))).as("giorno 7").isEqualTo(201);
        LocalDate ottavo = giornoAperto(settimo.plusDays(1));
        assertErrore(prenota(come("Ferrari"), "L20", ottavo.atTime(9, 0)), 409, "FASCIA_OLTRE_FINESTRA");
    }

    @Test
    void laQuintaPrenotazioneDelGiornoNoMaUnaAnnullataNonConta() throws Exception {
        LocalDate primo = giornoAperto(REALE.plusDays(1));
        clock.fissa(REALE.atTime(8, 0));
        ClienteHttp mancini = come("Mancini");   // 4 non annullate (L01 alle 9, 10, 11, 12) e una annullata (15)
        assertErrore(prenota(mancini, "L02", primo.atTime(16, 0)), 409, "LIMITE_PRENOTAZIONI_GIORNO");
        // un altro giorno è libero
        assertThat(stato(prenota(mancini, "L02", g(3).atTime(16, 0)))).isEqualTo(201);
        // annullandone una, quella del giorno si può fare
        int daAnnullare = jdbc.queryForObject("SELECT id FROM prenotazione WHERE utente_id = ? AND inizio_fascia = ?", Integer.class,
                utente("Mancini"), primo.atTime(12, 0));
        assertThat(stato(mancini.post("/api/v1/prenotazioni/" + daAnnullare + "/annullamento"))).isEqualTo(200);
        assertThat(stato(prenota(mancini, "L02", primo.atTime(16, 0)))).isEqualTo(201);
        assertErrore(prenota(mancini, "L03", primo.atTime(17, 0)), 409, "LIMITE_PRENOTAZIONI_GIORNO");
    }

    @Test
    void laRisorsaTornaLiberaDopoL_annullamento() throws Exception {
        LocalDateTime fascia = g(3).atTime(10, 0);
        MvcResult prima = prenota(come("Ferrari"), "L20", fascia);
        assertErrore(prenota(come("Costa"), "L20", fascia), 409, "RISORSA_GIA_PRENOTATA");
        int id = Integer.parseInt(campo(prima, "$.id"));
        assertThat(stato(come("Ferrari").post("/api/v1/prenotazioni/" + id + "/annullamento"))).isEqualTo(200);
        assertThat(stato(prenota(come("Costa"), "L20", fascia))).as("RB-16: l'annullata non occupa").isEqualTo(201);
    }

    @Test
    void ilCorpoNonValidoDa400() throws Exception {
        ClienteHttp c = come("Ferrari");
        for (String errato : List.of("{}", "{\"risorsaId\":1}", "{\"inizioFascia\":\"" + iso(g(3).atTime(10, 0)) + "\"}",
                "{\"risorsaId\":0,\"inizioFascia\":\"" + iso(g(3).atTime(10, 0)) + "\"}",
                "{\"risorsaId\":\"x\",\"inizioFascia\":\"" + iso(g(3).atTime(10, 0)) + "\"}",
                "{\"risorsaId\":1,\"inizioFascia\":\"12/11/2026 10:00\"}",
                "{\"risorsaId\":1,\"inizioFascia\":\"domani\"}", "non json")) {
            assertErrore(c.post("/api/v1/prenotazioni", errato), 400, "RICHIESTA_NON_VALIDA");
        }
    }

    // ------------------------------------------------------------------ EP-41

    @Test
    void lePrenotazioniDelUtenteConFiltriEPaginazione() throws Exception {
        ClienteHttp ferrari = come("Ferrari");
        assertThat(stato(prenota(ferrari, "L20", g(3).atTime(11, 0)))).isEqualTo(201);
        assertThat(stato(prenota(ferrari, "L20", g(3).atTime(9, 0)))).isEqualTo(201);
        assertThat(stato(prenota(ferrari, "L21", g(4).atTime(9, 0)))).isEqualTo(201);

        MvcResult r = ferrari.get("/api/v1/me/prenotazioni");
        assertThat(lista(r, "$.contenuto[*].inizioFascia")).as("da oggi, per fascia crescente").containsExactly(
                iso(g(3).atTime(9, 0)), iso(g(3).atTime(11, 0)), iso(g(4).atTime(9, 0)));
        assertThat(lista(r, "$.contenuto[*].annullabile")).containsOnly(true);
        assertThat(campo(r, "$.totaleElementi")).isEqualTo("3");
        assertThat(corpo(r)).doesNotContain("\"content\"").doesNotContain("pageable");

        // con un periodo che parte nel passato si vedono lo storico e gli stati
        LocalDate dal = REALE.minusDays(20);
        MvcResult storico = ferrari.get("/api/v1/me/prenotazioni?da=" + dal + "&a=" + REALE.minusDays(1));
        assertThat(lista(storico, "$.contenuto[*].stato")).containsExactlyInAnyOrder("UTILIZZATA", "MANCATA_PRESENTAZIONE", "ANNULLATA");
        assertThat(lista(storico, "$.contenuto[*].annullabile")).as("le non confermate non si annullano").containsOnly(false);
        assertThat(lista(ferrari.get("/api/v1/me/prenotazioni?da=" + dal + "&stato=MANCATA_PRESENTAZIONE"), "$.contenuto"))
                .hasSize(1);
        assertThat(lista(ferrari.get("/api/v1/me/prenotazioni?da=" + g(3) + "&a=" + g(3)), "$.contenuto")).hasSize(2);
        assertThat(lista(ferrari.get("/api/v1/me/prenotazioni?dimensione=2&pagina=1"), "$.contenuto")).hasSize(1);
        assertThat(campo(ferrari.get("/api/v1/me/prenotazioni?dimensione=2"), "$.totalePagine")).isEqualTo("2");

        // le prenotazioni degli altri non si vedono; un utente senza prenotazioni ha un elenco vuoto
        assertThat(lista(come("Fontana").get("/api/v1/me/prenotazioni"), "$.contenuto")).isEmpty();
        assertErrore(ferrari.get("/api/v1/me/prenotazioni?da=" + g(3) + "&a=" + G0), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(ferrari.get("/api/v1/me/prenotazioni?stato=boh"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(ferrari.get("/api/v1/me/prenotazioni?da=ieri"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(ferrari.get("/api/v1/me/prenotazioni?dimensione=0"), 400, "RICHIESTA_NON_VALIDA");
    }

    // ------------------------------------------------------------------ EP-42

    @Test
    void l_annullamentoFinoAlleOtto00e59PerLeDieci() throws Exception {
        LocalDate giorno = g(3);
        Object[][] casi = {
            { giorno.minusDays(1).atTime(18, 0), 200 },
            { giorno.atTime(7, 59, 0), 200 },        // 2h01 prima
            { giorno.atTime(8, 0, 0), 200 },         // 2h00 prima
            { giorno.atTime(8, 0, 59), 200 },        // l'ultimo istante accettato
            { giorno.atTime(8, 1, 0), 409 },         // 1h59 prima
            { giorno.atTime(9, 59, 59), 409 },
            { giorno.atTime(10, 30, 0), 409 },
        };
        int n = 21;
        for (Object[] caso : casi) {
            LocalDateTime ora = (LocalDateTime) caso[0];
            int id = inserisci("Ferrari", "L" + n++, giorno.atTime(10, 0), "CONFERMATA");
            clock.fissa(ora);
            MvcResult r = come("Ferrari").post("/api/v1/prenotazioni/" + id + "/annullamento");
            if ((int) caso[1] == 200) {
                assertThat(stato(r)).as("alle %s: %s", ora, corpo(r)).isEqualTo(200);
                assertThat(campo(r, "$.stato")).isEqualTo("ANNULLATA");
                assertThat(campo(r, "$.annullataIl")).isEqualTo(iso(ora));
                assertThat(campo(r, "$.annullabile")).isEqualTo("false");
                assertThat(statoDi(id)).isEqualTo("ANNULLATA");
            } else {
                assertErrore(r, 409, "ANNULLAMENTO_OLTRE_LIMITE");
                assertThat(statoDi(id)).as("alle %s", ora).isEqualTo("CONFERMATA");
            }
        }
    }

    @Test
    void l_annullamentoControllaProprietarioTesseraEStatoNellOrdineDiSd4() throws Exception {
        LocalDate giorno = g(3);
        int deiFerrari = inserisci("Ferrari", "L20", giorno.atTime(12, 0), "CONFERMATA");
        // 404 prima di tutto
        assertErrore(come("Ferrari").post("/api/v1/prenotazioni/99999/annullamento"), 404, "PRENOTAZIONE_NON_TROVATA");
        // la prenotazione di un altro: 403 (C-12), anche per chi ha la tessera scaduta
        assertErrore(come("Costa").post("/api/v1/prenotazioni/" + deiFerrari + "/annullamento"), 403, "ACCESSO_NEGATO");
        assertErrore(come("Gallo").post("/api/v1/prenotazioni/" + deiFerrari + "/annullamento"), 403, "ACCESSO_NEGATO");
        assertThat(statoDi(deiFerrari)).isEqualTo("CONFERMATA");
        // tessera scaduta: nemmeno la propria si annulla (C-08)
        int diGallo = inserisci("Gallo", "L21", giorno.atTime(12, 0), "CONFERMATA");
        assertErrore(come("Gallo").post("/api/v1/prenotazioni/" + diGallo + "/annullamento"), 409, "TESSERA_NON_VALIDA");
        // già annullata o utilizzata: NON_CONFERMATA, anche oltre il limite
        assertThat(stato(come("Ferrari").post("/api/v1/prenotazioni/" + deiFerrari + "/annullamento"))).isEqualTo(200);
        MvcResult ancora = come("Ferrari").post("/api/v1/prenotazioni/" + deiFerrari + "/annullamento");
        assertErrore(ancora, 409, "PRENOTAZIONE_NON_CONFERMATA");
        assertThat(campo(ancora, "$.messaggio")).contains("ANNULLATA");
        int utilizzata = inserisci("Ferrari", "L22", giorno.atTime(9, 0), "UTILIZZATA");
        clock.fissa(giorno.atTime(9, 30));
        assertErrore(come("Ferrari").post("/api/v1/prenotazioni/" + utilizzata + "/annullamento"), 409, "PRENOTAZIONE_NON_CONFERMATA");
    }

    // ------------------------------------------------------------------ EP-43

    @Test
    void ElencoPerIlCheckInConFiltriEOrdine() throws Exception {
        LocalDate giorno = g(3);
        inserisci("Ferrari", "L21", giorno.atTime(10, 0), "CONFERMATA");
        inserisci("Costa", "L20", giorno.atTime(10, 0), "CONFERMATA");
        inserisci("Fontana", "S02", giorno.atTime(9, 0), "CONFERMATA");
        inserisci("Mancini", "L22", giorno.atTime(11, 0), "UTILIZZATA");
        inserisci("Colombo", "L23", giorno.atTime(11, 0), "ANNULLATA");
        ClienteHttp operatore = come("Marino");

        MvcResult r = operatore.get("/api/v1/prenotazioni?data=" + giorno);
        assertThat(lista(r, "$.contenuto[*].risorsa.codice")).as("solo le confermate, per fascia e poi codice")
                .containsExactly("S02", "L20", "L21");
        assertThat(campo(r, "$.contenuto[1].utente.cognome")).isEqualTo("Costa");
        assertThat(campo(r, "$.contenuto[0].risorsa.spazio.nome")).isEqualTo("Sala studio");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&stato=UTILIZZATA"), "$.contenuto[*].risorsa.codice"))
                .containsExactly("L22");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&stato=ANNULLATA"), "$.contenuto[*].risorsa.codice"))
                .containsExactly("L23");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&spazioId=" + spazio("SALA_STUDIO")), "$.contenuto[*].risorsa.codice"))
                .containsExactly("S02");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&utenteId=" + utente("Costa")), "$.contenuto[*].risorsa.codice"))
                .containsExactly("L20");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&spazioId=900"), "$.contenuto")).isEmpty();
        assertThat(campo(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&dimensione=2"), "$.totalePagine")).isEqualTo("2");
        assertThat(lista(operatore.get("/api/v1/prenotazioni?data=" + g(6)), "$.contenuto")).isEmpty();

        assertErrore(operatore.get("/api/v1/prenotazioni"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prenotazioni?data=oggi"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&stato=boh"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/prenotazioni?data=" + giorno + "&utenteId=-1"), 400, "RICHIESTA_NON_VALIDA");
        assertThat(stato(come("Santoro").get("/api/v1/prenotazioni?data=" + giorno))).as("anche il bibliotecario").isEqualTo(200);
    }

    // ------------------------------------------------------------------ EP-44

    @Test
    void ilCheckInDaHhZeroZeroAHhQuindiciCinquantanove() throws Exception {
        LocalDate giorno = g(3);
        int n = 20;
        Object[][] casi = {
            { giorno.atTime(9, 59, 59), "CHECKIN_NON_ANCORA_APERTO" },
            { giorno.minusDays(1).atTime(10, 0), "CHECKIN_NON_ANCORA_APERTO" },
            { giorno.atTime(10, 0, 0), null },
            { giorno.atTime(10, 7, 30), null },
            { giorno.atTime(10, 15, 59), null },
            { giorno.atTime(10, 16, 0), "CHECKIN_SCADUTO" },
            { giorno.atTime(11, 0, 0), "CHECKIN_SCADUTO" },
        };
        for (Object[] caso : casi) {
            LocalDateTime ora = (LocalDateTime) caso[0];
            int id = inserisci("Ferrari", "L" + n++, giorno.atTime(10, 0), "CONFERMATA");
            clock.fissa(ora);
            MvcResult r = come("Marino").post("/api/v1/prenotazioni/" + id + "/check-in");
            if (caso[1] == null) {
                assertThat(stato(r)).as("alle %s: %s", ora, corpo(r)).isEqualTo(200);
                assertThat(campo(r, "$.stato")).isEqualTo("UTILIZZATA");
                assertThat(campo(r, "$.checkInIl")).isEqualTo(iso(ora));
                assertThat(statoDi(id)).isEqualTo("UTILIZZATA");
            } else {
                assertErrore(r, 409, (String) caso[1]);
                assertThat(statoDi(id)).as("alle %s", ora).isEqualTo("CONFERMATA");
            }
        }
    }

    @Test
    void ilCheckInDopoIlJobEUnaPrenotazioneNonPiuConfermata() throws Exception {
        LocalDate giorno = g(3);
        int id = inserisci("Ferrari", "L20", giorno.atTime(10, 0), "CONFERMATA");
        clock.fissa(giorno.atTime(10, 16, 0));
        ClienteHttp operatore = come("Marino");
        assertErrore(operatore.post("/api/v1/prenotazioni/" + id + "/check-in"), 409, "CHECKIN_SCADUTO");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione WHERE id = ? AND stato = 'CONFERMATA'", Integer.class, id)).isEqualTo(1);
        jdbc.update("UPDATE prenotazione SET stato = 'MANCATA_PRESENTAZIONE' WHERE id = ?", id); // come il job
        assertErrore(operatore.post("/api/v1/prenotazioni/" + id + "/check-in"), 409, "PRENOTAZIONE_NON_CONFERMATA");
    }

    @Test
    @DisplayName("Il check-in non si ripete e non si fa su prenotazioni annullate o inesistenti")
    void checkInNonSiRipeteNeSuAnnullateOInesistenti() throws Exception {
        LocalDate giorno = g(3);
        clock.fissa(giorno.atTime(10, 5));
        ClienteHttp operatore = come("Marino");
        int id = inserisci("Ferrari", "L20", giorno.atTime(10, 0), "CONFERMATA");
        assertThat(stato(operatore.post("/api/v1/prenotazioni/" + id + "/check-in"))).isEqualTo(200);
        assertErrore(operatore.post("/api/v1/prenotazioni/" + id + "/check-in"), 409, "PRENOTAZIONE_NON_CONFERMATA");
        int annullata = inserisci("Costa", "L21", giorno.atTime(10, 0), "ANNULLATA");
        assertErrore(operatore.post("/api/v1/prenotazioni/" + annullata + "/check-in"), 409, "PRENOTAZIONE_NON_CONFERMATA");
        assertErrore(operatore.post("/api/v1/prenotazioni/99999/check-in"), 404, "PRENOTAZIONE_NON_TROVATA");
        // il check-in lo registra il personale: l'utente non può (RB-18)
        int altra = inserisci("Fontana", "L22", giorno.atTime(10, 0), "CONFERMATA");
        assertErrore(come("Fontana").post("/api/v1/prenotazioni/" + altra + "/check-in"), 403, "ACCESSO_NEGATO");
        assertThat(stato(come("Santoro").post("/api/v1/prenotazioni/" + altra + "/check-in"))).as("anche il bibliotecario").isEqualTo(200);
    }
}
