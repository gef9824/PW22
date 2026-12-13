package it.biblioteca.catalogo;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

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

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * EP-20…EP-31 sul catalogo dei dati dimostrativi (12 titoli, 27 copie): ricerca per criterio, termini ignorati (API-18),
 * paginazione (V-15), ordinamenti, scritture con l'ordine dei controlli di 2.4, ritiro delle copie (C-09), accessi.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class CatalogoHttpTest {

    private static final String BIBLIOTECARIO = "bruno.santoro@biblioteca.example";
    private static final String OPERATORE = "gloria.marino@biblioteca.example";
    private static final String UTENTE = "giulia.ferrari@utenti.example";
    private static final String PASSWORD = "PasswordDemo1";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;

    private ClienteHttp visitatore;
    private ClienteHttp bibliotecario;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        visitatore = new ClienteHttp(mvc).visitaPaginaPubblica();
        bibliotecario = accedutoComeDa(BIBLIOTECARIO);
    }

    private ClienteHttp accedutoComeDa(String email) throws Exception {
        ClienteHttp b = new ClienteHttp(mvc);
        assertThat(stato(b.accedi(email, PASSWORD))).isEqualTo(200);
        return b;
    }

    /** MockMvc codifica da solo l'URL: il testo si passa com'è', senza codificarlo due volte. */
    private static String q(String testo) {
        return testo;
    }

    private int idTitolo(String titolo) {
        return jdbc.queryForObject("SELECT id FROM titolo WHERE titolo = ?", Integer.class, titolo);
    }

    private List<String> titoli(MvcResult r) throws Exception {
        return lista(r, "$.contenuto[*].titolo");
    }

    // ------------------------------------------------------------------ EP-20 ricerca

    @Test
    void laRicercaPerTitoloTrovaIPrefissiELaDisponibilitaDelleCopie() throws Exception {
        MvcResult r = visitatore.get("/api/v1/titoli?criterio=TITOLO&q=" + q("promessi sposi"));
        assertThat(stato(r)).isEqualTo(200);
        assertThat(titoli(r)).containsExactly("I promessi sposi");
        assertThat(campo(r, "$.contenuto[0].autori[0].cognome")).isEqualTo("Manzoni");
        assertThat(campo(r, "$.contenuto[0].genere.nome")).isEqualTo("Narrativa");
        assertThat(campo(r, "$.contenuto[0].annoPubblicazione")).isEqualTo("1840");
        assertThat(campo(r, "$.contenuto[0].copieInServizio")).isEqualTo("3");
        assertThat(campo(r, "$.contenuto[0].copieDisponibili")).as("due delle 3 copie sono in prestito (Sara, Giulia)").isEqualTo("1");
        assertThat(lista(r, "$.terminiIgnorati")).isEmpty();

        // ricerca per prefisso, senza distinguere maiuscole e accenti
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=" + q("PROMES")))).containsExactly("I promessi sposi");
        MvcResult conCorti = visitatore.get("/api/v1/titoli?q=" + q("e questo è un UOMO"));
        assertThat(titoli(conCorti)).as("'e' e 'un' sono corti e si scartano").containsExactly("Se questo è un uomo");
        assertThat(lista(conCorti, "$.terminiIgnorati")).containsExactly("e", "è", "un");
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=" + q("questo uomo")))).containsExactly("Se questo è un uomo");
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=" + q("e questo e un uomo")))).as("ogni termine e' obbligatorio")
                .containsExactly("Se questo è un uomo");
    }

    @Test
    @DisplayName("I termini corti o nella lista sono scartati, riportati nella risposta e non svuotano la ricerca")
    void terminiCortiOInListaScartatiERiportati() throws Exception {
        MvcResult r = visitatore.get("/api/v1/titoli?q=" + q("la storia"));
        assertThat(titoli(r)).containsExactly("La storia");
        assertThat(lista(r, "$.terminiIgnorati")).containsExactly("la");

        MvcResult soloIgnorati = visitatore.get("/api/v1/titoli?q=" + q("la di"));
        assertThat(stato(soloIgnorati)).as("nessun termine utile: elenco vuoto, non un errore").isEqualTo(200);
        assertThat(titoli(soloIgnorati)).isEmpty();
        assertThat(campo(soloIgnorati, "$.totaleElementi")).isEqualTo("0");
        assertThat(lista(soloIgnorati, "$.terminiIgnorati")).containsExactly("la", "di");
    }

    @Test
    void ilTestoMalevoloOConOperatoriNonDaErrori() throws Exception {
        for (String testo : List.of("'; DROP TABLE titolo; --", "+* -\" ( <> ~ @", "%", "\"promessi", "promessi*", "(((", "\\")) {
            MvcResult r = visitatore.get("/api/v1/titoli?q=" + q(testo));
            assertThat(stato(r)).as(testo).isEqualTo(200);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM titolo", Integer.class)).isEqualTo(12);
        for (String testo : List.of("%", "_", "!")) {
            assertThat(stato(bibliotecario.get("/api/v1/autori?q=" + q(testo + testo)))).as(testo).isEqualTo(200);
        }
    }

    @Test
    void laRicercaPerAutoreUsaIlNomeEIlCognome() throws Exception {
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=AUTORE&q=calvino"))).containsExactly("Il barone rampante");
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=AUTORE&q=" + q("italo calvino"))))
                .containsExactly("Il barone rampante");
        // Levi e Levi-Montalcini: lo stesso prefisso trova entrambi
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=AUTORE&q=levi")))
                .containsExactlyInAnyOrder("Se questo è un uomo", "Elogio dell'imperfezione");
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=AUTORE&q=" + q("manzoni di")))).as("'di' ignorato")
                .containsExactly("I promessi sposi");
    }

    @Test
    void laRicercaPerIsbnEsattaAncheConTrattiESpazi() throws Exception {
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=ISBN&q=9788800000011"))).containsExactly("I promessi sposi");
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=ISBN&q=" + q("978-88-0000-0011"))))
                .containsExactly("I promessi sposi");
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=ISBN&q=9788899999999"))).isEmpty();
        assertErrore(visitatore.get("/api/v1/titoli?criterio=ISBN&q=12345"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void laRicercaPerGenereUsaGenereIdENonUnTesto() throws Exception {
        int poesia = jdbc.queryForObject("SELECT id FROM genere WHERE nome = 'Poesia'", Integer.class);
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + poesia)))
                .containsExactly("La divina commedia");
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=999"))).isEmpty();

        // il genere come filtro degli altri criteri
        int ragazzi = jdbc.queryForObject("SELECT id FROM genere WHERE nome = 'Ragazzi'", Integer.class);
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=pinocchio&genereId=" + ragazzi))).containsExactly("Le avventure di Pinocchio");
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=pinocchio&genereId=" + poesia))).isEmpty();
    }

    @Test
    void ilTestoMancanteOCriterioNonValidoDa400() throws Exception {
        assertErrore(visitatore.get("/api/v1/titoli"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?criterio=TITOLO&q="), 400, "RICHIESTA_NON_VALIDA");
        MvcResult senzaGenere = visitatore.get("/api/v1/titoli?criterio=GENERE");
        assertErrore(senzaGenere, 400, "RICHIESTA_NON_VALIDA");
        assertThat(campo(senzaGenere, "$.campi[0].campo")).isEqualTo("genereId");
        assertErrore(visitatore.get("/api/v1/titoli?criterio=FANTASIA&q=x"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?q=x&ordina=prezzo"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?q=promessi&pagina=-1"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?q=promessi&dimensione=0"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?q=promessi&dimensione=101"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(visitatore.get("/api/v1/titoli?q=promessi&soloDisponibili=forse"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void soloDisponibiliEscludeITitoliSenzaCopieLibere() throws Exception {
        jdbc.update("UPDATE copia SET ritirata = TRUE WHERE titolo_id = ?", idTitolo("Le avventure di Pinocchio"));
        List<String> tutti = titoli(visitatore.get("/api/v1/titoli?criterio=GENERE&genereId="
                + jdbc.queryForObject("SELECT id FROM genere WHERE nome = 'Ragazzi'", Integer.class)));
        assertThat(tutti).containsExactly("Le avventure di Pinocchio");
        MvcResult disponibili = visitatore.get("/api/v1/titoli?criterio=GENERE&soloDisponibili=true&genereId="
                + jdbc.queryForObject("SELECT id FROM genere WHERE nome = 'Ragazzi'", Integer.class));
        assertThat(titoli(disponibili)).isEmpty();
        // una copia ritirata non è disponibile, una in prestito neppure
        assertThat(titoli(visitatore.get("/api/v1/titoli?q=promessi&soloDisponibili=true"))).containsExactly("I promessi sposi");
    }

    @Test
    void paginazioneEOrdinamentiConPaginaDiApi06() throws Exception {
        int genere = jdbc.queryForObject("SELECT id FROM genere WHERE nome = 'Narrativa'", Integer.class);
        MvcResult prima = visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere + "&dimensione=4");
        assertThat(campo(prima, "$.totaleElementi")).isEqualTo("8");
        assertThat(campo(prima, "$.totalePagine")).isEqualTo("2");
        assertThat(campo(prima, "$.pagina")).isEqualTo("0");
        assertThat(campo(prima, "$.dimensione")).isEqualTo("4");
        assertThat(titoli(prima)).hasSize(4);
        MvcResult seconda = visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere + "&dimensione=4&pagina=1");
        assertThat(titoli(seconda)).hasSize(4).doesNotContainAnyElementsOf(titoli(prima));
        assertThat(titoli(visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere + "&dimensione=4&pagina=2")))
                .as("pagina oltre l'ultima: vuota, non un errore").isEmpty();

        // le chiavi della pagina sono solo quelle di API-06 più terminiIgnorati (V-15)
        assertThat(corpo(prima)).doesNotContain("\"content\"").doesNotContain("pageable").doesNotContain("\"sort\"");
        assertThat(campo(prima, "$.terminiIgnorati")).isEqualTo("[]");

        // ordine per titolo (predefinito) e per anno (dal più recente)
        List<String> perTitolo = titoli(visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere));
        assertThat(perTitolo).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER.thenComparing(String::compareTo));
        MvcResult perAnno = visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere + "&ordina=anno");
        List<Integer> anni = lista(perAnno, "$.contenuto[*].annoPubblicazione");
        assertThat(anni).isSortedAccordingTo(java.util.Comparator.reverseOrder());

        // per disponibilità: prima i titoli con più copie libere (I promessi sposi ne ha 2 su 3, Il nome della rosa 3)
        MvcResult perDisponibilita = visitatore.get("/api/v1/titoli?criterio=GENERE&genereId=" + genere + "&ordina=disponibilita");
        List<Integer> libere = lista(perDisponibilita, "$.contenuto[*].copieDisponibili");
        assertThat(libere).isSortedAccordingTo(java.util.Comparator.reverseOrder());
    }

    // ------------------------------------------------------------------ EP-21, EP-22

    @Test
    void laSchedaDelTitoloEIGeneri() throws Exception {
        MvcResult scheda = visitatore.get("/api/v1/titoli/" + idTitolo("Il nome della rosa"));
        assertThat(stato(scheda)).isEqualTo(200);
        assertThat(campo(scheda, "$.titolo")).isEqualTo("Il nome della rosa");
        assertThat(campo(scheda, "$.isbn")).isEqualTo("9788800000035");
        assertThat(campo(scheda, "$.annoPubblicazione")).as("numero, non testo").isEqualTo("1980");
        assertThat(corpo(scheda)).contains("\"annoPubblicazione\":1980");
        assertThat(campo(scheda, "$.copieDisponibili")).as("3 copie, una in prestito (Marco)").isEqualTo("2");
        assertErrore(visitatore.get("/api/v1/titoli/9999"), 404, "TITOLO_NON_TROVATO");

        MvcResult generi = visitatore.get("/api/v1/generi");
        assertThat(lista(generi, "$[*].nome")).containsExactly("Narrativa", "Poesia", "Ragazzi", "Scienze");
    }

    // ------------------------------------------------------------------ EP-23, EP-24, EP-25

    @Test
    void ricercaECreazioneDegliAutori() throws Exception {
        MvcResult r = bibliotecario.get("/api/v1/autori?q=Le");
        assertThat(lista(r, "$[*].cognome")).containsExactly("Levi", "Levi-Montalcini");
        assertErrore(bibliotecario.get("/api/v1/autori?q=L"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(bibliotecario.get("/api/v1/autori"), 400, "RICHIESTA_NON_VALIDA");

        MvcResult creato = bibliotecario.post("/api/v1/autori", "{\"cognome\":\"Calvino\",\"nome\":\"Italo\"}");
        assertThat(stato(creato)).as(corpo(creato)).isEqualTo(201);
        assertThat(creato.getResponse().getHeader("Location")).startsWith("/api/v1/autori/");
        // due autori omonimi sono ammessi; il nome è facoltativo
        assertThat(stato(bibliotecario.post("/api/v1/autori", "{\"cognome\":\"Calvino\",\"nome\":\"Italo\"}"))).isEqualTo(201);
        MvcResult senzaNome = bibliotecario.post("/api/v1/autori", "{\"cognome\":\"Aa.Vv.\"}");
        assertThat(stato(senzaNome)).isEqualTo(201);
        assertThat(corpo(senzaNome)).contains("\"nome\":null");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM autore WHERE cognome = 'Calvino'", Integer.class)).isEqualTo(3);
        assertErrore(bibliotecario.post("/api/v1/autori", "{\"cognome\":\"  \"}"), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(bibliotecario.post("/api/v1/autori", "{\"cognome\":\"" + "x".repeat(81) + "\"}"), 400, "RICHIESTA_NON_VALIDA");
    }

    @Test
    void ilGenereEUnicoSenzaDistinguereMaiuscoleEAccenti() throws Exception {
        MvcResult creato = bibliotecario.post("/api/v1/generi", "{\"nome\":\"Saggistica\"}");
        assertThat(stato(creato)).isEqualTo(201);
        assertThat(creato.getResponse().getHeader("Location")).startsWith("/api/v1/generi/");
        assertErrore(bibliotecario.post("/api/v1/generi", "{\"nome\":\"saggistica\"}"), 409, "GENERE_GIA_PRESENTE");
        assertErrore(bibliotecario.post("/api/v1/generi", "{\"nome\":\"NARRATIVA\"}"), 409, "GENERE_GIA_PRESENTE");
        assertErrore(bibliotecario.post("/api/v1/generi", "{\"nome\":\"\"}"), 400, "RICHIESTA_NON_VALIDA");
        assertThat(lista(visitatore.get("/api/v1/generi"), "$[*].nome"))
                .containsExactly("Narrativa", "Poesia", "Ragazzi", "Saggistica", "Scienze");
    }

    // ------------------------------------------------------------------ EP-26, EP-27

    private String corpoTitolo(String isbn, int genereId, String autori) {
        return "{\"isbn\":" + (isbn == null ? "null" : "\"" + isbn + "\"") + ",\"titolo\":\"Il sentiero dei nidi di ragno\","
                + "\"editore\":\"Einaudi\",\"annoPubblicazione\":1947,\"genereId\":" + genereId + ",\"autoreIds\":" + autori + "}";
    }

    private int genere(String nome) {
        return jdbc.queryForObject("SELECT id FROM genere WHERE nome = ?", Integer.class, nome);
    }

    private int autore(String cognome) {
        return jdbc.queryForObject("SELECT id FROM autore WHERE cognome = ?", Integer.class, cognome);
    }

    @Test
    void inserireUnTitoloNasceSenzaCopieEControllaNellOrdineDi2_4() throws Exception {
        int narrativa = genere("Narrativa");
        int calvino = autore("Calvino");
        MvcResult r = bibliotecario.post("/api/v1/titoli", corpoTitolo("9788804668237", narrativa, "[" + calvino + "]"));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        assertThat(r.getResponse().getHeader("Location")).startsWith("/api/v1/titoli/");
        assertThat(campo(r, "$.copieDisponibili")).isEqualTo("0");
        assertThat(campo(r, "$.copieInServizio")).isEqualTo("0");
        assertThat(campo(r, "$.autori[0].cognome")).isEqualTo("Calvino");
        assertThat(campo(r, "$.genere.nome")).isEqualTo("Narrativa");
        assertThat(stato(visitatore.get(r.getResponse().getHeader("Location")))).isEqualTo(200);

        // ISBN e editore facoltativi
        assertThat(stato(bibliotecario.post("/api/v1/titoli", corpoTitolo(null, narrativa, "[" + calvino + "]")))).isEqualTo(201);

        // 404 genere prima di 404 autore, poi 409 ISBN
        assertErrore(bibliotecario.post("/api/v1/titoli", corpoTitolo("9788804668999", 999, "[99999]")), 404, "GENERE_NON_TROVATO");
        assertErrore(bibliotecario.post("/api/v1/titoli", corpoTitolo("9788804668999", narrativa, "[" + calvino + ",99999]")), 404,
                "AUTORE_NON_TROVATO");
        assertErrore(bibliotecario.post("/api/v1/titoli", corpoTitolo("9788804668237", narrativa, "[" + calvino + "]")), 409,
                "ISBN_GIA_PRESENTE");
        assertErrore(bibliotecario.post("/api/v1/titoli", corpoTitolo("9788804668237", 999, "[" + calvino + "]")), 404,
                "GENERE_NON_TROVATO");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM titolo", Integer.class)).as("nessun titolo parziale").isEqualTo(14);
    }

    @Test
    void iCampiDelTitoloHannoIVincoliDi2_4_2() throws Exception {
        int narrativa = genere("Narrativa");
        String autori = "[" + autore("Calvino") + "]";
        for (String corpoErrato : List.of(
                corpoTitolo("978880466823", narrativa, autori),                    // ISBN di 12 cifre
                corpoTitolo("97888046682370", narrativa, autori),                  // 14 cifre
                corpoTitolo("97888046682AB", narrativa, autori),                   // non numerico
                corpoTitolo(null, narrativa, "[]"),                                // nessun autore
                corpoTitolo(null, narrativa, "[" + autore("Calvino") + "," + autore("Calvino") + "]"), // duplicati
                corpoTitolo(null, narrativa, "[0]"),                               // id non valido
                corpoTitolo(null, 0, autori),                                      // genere non valido
                corpoTitolo(null, narrativa, autori).replace("1947", "1449"),      // anno troppo vecchio
                corpoTitolo(null, narrativa, autori).replace("1947", "2101"),
                corpoTitolo(null, narrativa, autori).replace("Il sentiero dei nidi di ragno", "   "),
                corpoTitolo(null, narrativa, autori).replace("Il sentiero dei nidi di ragno", "t".repeat(256)),
                corpoTitolo(null, narrativa, autori).replace("Einaudi", "e".repeat(121)),
                "{}", "non json")) {
            assertErrore(bibliotecario.post("/api/v1/titoli", corpoErrato), 400, "RICHIESTA_NON_VALIDA");
        }
        // al limite: anno 1450 e 2100, titolo di 255 caratteri, editore di 120
        assertThat(stato(bibliotecario.post("/api/v1/titoli", corpoTitolo(null, narrativa, autori).replace("1947", "1450")
                .replace("Il sentiero dei nidi di ragno", "t".repeat(255)).replace("Einaudi", "e".repeat(120))))).isEqualTo(201);
        assertThat(stato(bibliotecario.post("/api/v1/titoli", corpoTitolo(null, narrativa, autori).replace("1947", "2100"))))
                .isEqualTo(201);
    }

    @Test
    @DisplayName("Modificare un titolo sostituisce tutti i dati e non va in conflitto con sé stesso")
    void modificaTitoloSostituisceTuttoSenzaConflitto() throws Exception {
        int id = idTitolo("Il barone rampante");
        int narrativa = genere("Narrativa");
        int morante = autore("Morante");
        String url = "/api/v1/titoli/" + id;

        // stesso ISBN del titolo stesso: nessun conflitto; autori e genere sostituiti
        MvcResult r = bibliotecario.put(url, corpoTitolo("9788800000028", genere("Ragazzi"), "[" + morante + "," + autore("Calvino") + "]"));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.genere.nome")).isEqualTo("Ragazzi");
        assertThat(lista(r, "$.autori[*].cognome")).containsExactly("Calvino", "Morante");
        assertThat(campo(r, "$.titolo")).isEqualTo("Il sentiero dei nidi di ragno");
        assertThat(campo(r, "$.copieInServizio")).as("le copie non cambiano").isEqualTo("2");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM titolo_autore WHERE titolo_id = ?", Integer.class, id)).isEqualTo(2);

        // sostituzione con meno autori: gli altri legami spariscono
        MvcResult uno = bibliotecario.put(url, corpoTitolo(null, narrativa, "[" + morante + "]"));
        assertThat(lista(uno, "$.autori[*].cognome")).containsExactly("Morante");
        assertThat(campo(uno, "$.isbn")).as("ISBN tolto").isEqualTo("null");

        // ISBN di un altro titolo: 409; ordine 404 titolo, 404 genere, 404 autore, 409
        assertErrore(bibliotecario.put(url, corpoTitolo("9788800000011", narrativa, "[" + morante + "]")), 409, "ISBN_GIA_PRESENTE");
        assertErrore(bibliotecario.put("/api/v1/titoli/9999", corpoTitolo(null, 999, "[99999]")), 404, "TITOLO_NON_TROVATO");
        assertErrore(bibliotecario.put(url, corpoTitolo("9788800000011", 999, "[99999]")), 404, "GENERE_NON_TROVATO");
        assertErrore(bibliotecario.put(url, corpoTitolo("9788800000011", narrativa, "[99999]")), 404, "AUTORE_NON_TROVATO");
        assertErrore(bibliotecario.put(url, "{}"), 400, "RICHIESTA_NON_VALIDA");
    }

    // ------------------------------------------------------------------ EP-28, EP-29, EP-30, EP-31

    @Test
    void elencoEAggiuntaDelleCopie() throws Exception {
        int id = idTitolo("I promessi sposi");
        MvcResult elenco = bibliotecario.get("/api/v1/titoli/" + id + "/copie");
        assertThat(lista(elenco, "$[*].codiceInventario")).containsExactly("INV-000001", "INV-000002", "INV-000003");
        assertThat(lista(elenco, "$[*].inPrestito")).containsExactly(true, true, false);
        assertThat(campo(elenco, "$[0].titolo.titolo")).isEqualTo("I promessi sposi");
        assertErrore(bibliotecario.get("/api/v1/titoli/9999/copie"), 404, "TITOLO_NON_TROVATO");

        MvcResult nuova = bibliotecario.post("/api/v1/titoli/" + id + "/copie", "{\"codiceInventario\":\"BC-000123\"}");
        assertThat(stato(nuova)).as(corpo(nuova)).isEqualTo(201);
        assertThat(nuova.getResponse().getHeader("Location")).contains("codiceInventario=BC-000123");
        assertThat(campo(nuova, "$.ritirata")).isEqualTo("false");
        assertThat(campo(visitatore.get("/api/v1/titoli/" + id), "$.copieInServizio")).isEqualTo("4");

        // codice già usato, anche scritto con altre maiuscole e su un altro titolo (RB-05)
        assertErrore(bibliotecario.post("/api/v1/titoli/" + id + "/copie", "{\"codiceInventario\":\"bc-000123\"}"), 409,
                "CODICE_INVENTARIO_GIA_PRESENTE");
        assertErrore(bibliotecario.post("/api/v1/titoli/" + idTitolo("La storia") + "/copie", "{\"codiceInventario\":\"INV-000001\"}"),
                409, "CODICE_INVENTARIO_GIA_PRESENTE");
        assertErrore(bibliotecario.post("/api/v1/titoli/9999/copie", "{\"codiceInventario\":\"ZZ-1\"}"), 404, "TITOLO_NON_TROVATO");
        for (String codice : List.of("", "con spazio", "con/slash", "x".repeat(21), "caffè")) {
            assertErrore(bibliotecario.post("/api/v1/titoli/" + id + "/copie", "{\"codiceInventario\":\"" + codice + "\"}"), 400,
                    "RICHIESTA_NON_VALIDA");
        }
        assertThat(stato(bibliotecario.post("/api/v1/titoli/" + id + "/copie", "{\"codiceInventario\":\"" + "A".repeat(20) + "\"}")))
                .as("20 caratteri: al limite").isEqualTo(201);
    }

    @Test
    void ilRitiroDellaCopiaSegueC09() throws Exception {
        int promessi = idTitolo("I promessi sposi");
        int inPrestito = jdbc.queryForObject("SELECT id FROM copia WHERE codice_inventario = 'INV-000001'", Integer.class);
        int libera = jdbc.queryForObject("SELECT id FROM copia WHERE codice_inventario = 'INV-000003'", Integer.class);

        // copia con prestito aperto: 409 e la copia resta in servizio (la transazione è annullata)
        assertErrore(bibliotecario.post("/api/v1/copie/" + inPrestito + "/ritiro"), 409, "COPIA_CON_PRESTITO_APERTO");
        assertThat(jdbc.queryForObject("SELECT ritirata FROM copia WHERE id = ?", Boolean.class, inPrestito)).isFalse();

        MvcResult ritirata = bibliotecario.post("/api/v1/copie/" + libera + "/ritiro");
        assertThat(stato(ritirata)).as(corpo(ritirata)).isEqualTo(200);
        assertThat(campo(ritirata, "$.ritirata")).isEqualTo("true");
        MvcResult scheda = visitatore.get("/api/v1/titoli/" + promessi);
        assertThat(campo(scheda, "$.copieInServizio")).isEqualTo("2");
        assertThat(campo(scheda, "$.copieDisponibili")).as("la ritirata non e' disponibile: restano due copie in prestito").isEqualTo("0");

        assertErrore(bibliotecario.post("/api/v1/copie/" + libera + "/ritiro"), 409, "COPIA_RITIRATA");
        assertErrore(bibliotecario.post("/api/v1/copie/9999/ritiro"), 404, "COPIA_NON_TROVATA");

        // se è già ritirata vince COPIA_RITIRATA anche con un prestito (rimasto) aperto
        jdbc.update("UPDATE copia SET ritirata = TRUE WHERE id = ?", inPrestito);
        assertErrore(bibliotecario.post("/api/v1/copie/" + inPrestito + "/ritiro"), 409, "COPIA_RITIRATA");
    }

    @Test
    void trovareUnaCopiaDalCodiceDiInventario() throws Exception {
        ClienteHttp operatore = accedutoComeDa(OPERATORE);
        MvcResult r = operatore.get("/api/v1/copie?codiceInventario=inv-000001");
        assertThat(stato(r)).isEqualTo(200);
        assertThat(campo(r, "$.codiceInventario")).isEqualTo("INV-000001");
        assertThat(campo(r, "$.titolo.titolo")).isEqualTo("I promessi sposi");
        assertThat(campo(r, "$.inPrestito")).isEqualTo("true");
        assertThat(campo(operatore.get("/api/v1/copie?codiceInventario=INV-000003"), "$.inPrestito")).isEqualTo("false");
        assertThat(campo(operatore.get("/api/v1/copie?codiceInventario=INV-000027"), "$.ritirata")).isEqualTo("true");
        assertErrore(operatore.get("/api/v1/copie?codiceInventario=NON-ESISTE"), 404, "COPIA_NON_TROVATA");
        assertErrore(operatore.get("/api/v1/copie?codiceInventario="), 400, "RICHIESTA_NON_VALIDA");
        assertErrore(operatore.get("/api/v1/copie"), 400, "RICHIESTA_NON_VALIDA");
        assertThat(stato(bibliotecario.get("/api/v1/copie?codiceInventario=INV-000001"))).as("anche il bibliotecario").isEqualTo(200);
    }

    // ------------------------------------------------------------------ accessi

    @Test
    void laRicercaELaSchedaSonoPubblicheLeScrittureNo() throws Exception {
        assertThat(stato(visitatore.get("/api/v1/titoli?q=promessi"))).isEqualTo(200);
        assertThat(stato(visitatore.get("/api/v1/generi"))).isEqualTo(200);
        assertErrore(visitatore.post("/api/v1/generi", "{\"nome\":\"X\"}"), 401, "NON_AUTENTICATO");
        ClienteHttp utente = accedutoComeDa(UTENTE);
        assertErrore(utente.post("/api/v1/generi", "{\"nome\":\"X\"}"), 403, "ACCESSO_NEGATO");
        assertThat(stato(utente.get("/api/v1/titoli?q=promessi"))).isEqualTo(200);
        assertErrore(accedutoComeDa(OPERATORE).post("/api/v1/titoli/1/copie", "{\"codiceInventario\":\"X1\"}"), 403, "ACCESSO_NEGATO");
        assertErrore(accedutoComeDa(OPERATORE).get("/api/v1/autori?q=Le"), 403, "ACCESSO_NEGATO");
        assertErrore(bibliotecario.senzaCsrf().post("/api/v1/generi", "{\"nome\":\"Y\"}"), 403, "ACCESSO_NEGATO");
    }

    // ------------------------------------------------------------------ ordine dei controlli del servizio (API-07)

    @Test
    void unTitoloInesistenteVinceSuUnCodiceDiInventarioGiaUsato() throws Exception {
        assertErrore(bibliotecario.post("/api/v1/titoli/9999/copie", "{\"codiceInventario\":\"INV-000001\"}"), 404, "TITOLO_NON_TROVATO");
    }
}
