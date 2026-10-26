package it.biblioteca.comune;

import static it.biblioteca.test.Risposte.assertRichiestaNonValida;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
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
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.Json;
import it.biblioteca.test.ScriptSql;

/**
 * Dati non validi per tipo su ogni endpoint con corpo o parametri di catalogo, prestiti, prenotazioni, spazi, accesso e
 * password (V-19, 2.4 §2.4.2): campo mancante, vuoto o di soli spazi, oltre la lunghezza massima, fuori intervallo, formato
 * errato, tipo errato, paginazione fuori limiti. Ogni caso e' un 400 {@code RICHIESTA_NON_VALIDA} che nomina il campo (o,
 * quando il corpo non si legge, nessun campo). Quasi tutti i casi puntano a una risorsa che non esiste (id 9999): il 400 di
 * formato vince sul 404 (API-07). I dati non validi di tesseramento, profilo e personale sono in {@code UtentiHttpTest} e
 * {@code PersonaleHttpTest}.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ValidazioneHttpTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ServizioToken servizioToken;

    private ClienteHttp visitatore;
    private ClienteHttp utente;
    private ClienteHttp operatore;
    private ClienteHttp bibliotecario;
    private ClienteHttp admin;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        visitatore = new ClienteHttp(mvc).visitaPaginaPubblica();
        utente = AccessiDiProva.come(mvc, jdbc, servizioToken, "Ferrari");
        operatore = AccessiDiProva.come(mvc, jdbc, servizioToken, "Marino");
        bibliotecario = AccessiDiProva.come(mvc, jdbc, servizioToken, "Santoro");
        admin = AccessiDiProva.come(mvc, jdbc, servizioToken, "Moretti");
    }

    private static Map<String, Object> mappa(Object... coppie) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < coppie.length; i += 2) {
            m.put((String) coppie[i], coppie[i + 1]);
        }
        return m;
    }

    private static final Object ASSENTE = Json.ASSENTE;

    /** Un caso: descrizione, valore del campo, campo atteso nel 400 (nessuno se il corpo non si legge). */
    private record Caso(String descrizione, Object valore, String campo) {
    }

    private static Caso c(String descrizione, Object valore, String campo) {
        return new Caso(descrizione, valore, campo);
    }

    private static Caso illeggibile(String descrizione, Object valore) {
        return new Caso(descrizione, valore, null);
    }

    /** Invia, per ogni caso, il corpo {@code base} con il campo sostituito e controlla il 400. */
    private void provaCorpo(String ep, String metodo, String url, ClienteHttp cliente, Map<String, Object> base, String nomeCampo,
            List<Caso> casi) throws Exception {
        for (Caso caso : casi) {
            String corpo = Json.con(base, nomeCampo, caso.valore());
            MvcResult r = metodo.equals("PUT") ? cliente.put(url, corpo) : cliente.post(url, corpo);
            String descrizione = ep + " " + metodo + " " + url + ", " + nomeCampo + ": " + caso.descrizione();
            if (caso.campo() == null) {
                assertRichiestaNonValida(descrizione, r);
            } else {
                assertRichiestaNonValida(descrizione, r, caso.campo());
            }
        }
    }

    private void provaParametri(ClienteHttp cliente, List<String[]> casi) throws Exception {
        for (String[] caso : casi) {
            // {descrizione, url, campo atteso}
            MvcResult r = cliente.get(caso[1]);
            if (caso[2] == null) {
                assertRichiestaNonValida(caso[0] + " " + caso[1], r);
            } else {
                assertRichiestaNonValida(caso[0] + " " + caso[1], r, caso[2]);
            }
        }
    }

    private static List<Caso> testoObbligatorio(int massimo, String campo) {
        return List.of(c("assente", ASSENTE, campo), c("vuoto", "", campo), c("di soli spazi", "   ", campo),
                c("di " + (massimo + 1) + " caratteri", "x".repeat(massimo + 1), campo));
    }

    // ------------------------------------------------------------------ EP-01, EP-03

    @Test
    void accessoECambioPasswordConDatiNonValidi() throws Exception {
        Map<String, Object> accesso = mappa("email", "giulia.ferrari@utenti.example", "password", "PasswordDemo1");
        provaCorpo("EP-01", "POST", "/api/v1/autenticazione/accesso", visitatore, accesso, "email",
                List.of(c("assente", ASSENTE, "email"), c("vuota", "", "email"), c("di soli spazi", "  ", "email"),
                        c("di 255 caratteri", "a".repeat(250) + "@b.it", "email")));
        provaCorpo("EP-01", "POST", "/api/v1/autenticazione/accesso", visitatore, accesso, "password",
                List.of(c("assente", ASSENTE, "password"), c("vuota", "", "password"), c("di 201 caratteri", "p".repeat(201), "password"),
                        illeggibile("di tipo oggetto", Map.of())));

        Map<String, Object> cambio = mappa("passwordAttuale", "PasswordDemo1", "passwordNuova", "nuova-password-1");
        provaCorpo("EP-03", "PUT", "/api/v1/autenticazione/password", utente, cambio, "passwordAttuale",
                List.of(c("assente", ASSENTE, "passwordAttuale"), c("vuota", "", "passwordAttuale"),
                        c("di 201 caratteri", "p".repeat(201), "passwordAttuale")));
        provaCorpo("EP-03", "PUT", "/api/v1/autenticazione/password", utente, cambio, "passwordNuova",
                List.of(c("assente", ASSENTE, "passwordNuova"), c("di 7 caratteri", "abc1234", "passwordNuova"),
                        c("di 73 byte", "x".repeat(73), "passwordNuova"), c("vuota", "", "passwordNuova")));
    }

    // ------------------------------------------------------------------ catalogo

    @Test
    void autoriEGeneriConDatiNonValidi() throws Exception {
        provaCorpo("EP-24", "POST", "/api/v1/autori", bibliotecario, mappa("cognome", "Leopardi", "nome", "Giacomo"), "cognome",
                testoObbligatorio(80, "cognome"));
        provaCorpo("EP-24", "POST", "/api/v1/autori", bibliotecario, mappa("cognome", "Leopardi", "nome", "Giacomo"), "nome",
                List.of(c("di 81 caratteri", "x".repeat(81), "nome")));
        provaCorpo("EP-25", "POST", "/api/v1/generi", bibliotecario, mappa("nome", "Teatro"), "nome", testoObbligatorio(60, "nome"));
    }

    private static Map<String, Object> titolo() {
        return mappa("isbn", "9788804668237", "titolo", "Un titolo", "editore", "Un editore", "annoPubblicazione", 2019, "genereId", 1,
                "autoreIds", List.of(1));
    }

    @Test
    void titoloConDatiNonValidiPerInserimentoEModifica() throws Exception {
        List<Object[]> gruppi = List.of(
                new Object[] { "isbn", List.of(c("di 12 cifre", "123456789012", "isbn"), c("di 14 cifre", "97888046682379", "isbn"),
                        c("con una lettera", "978880466823A", "isbn"), c("con i trattini", "978-88-04-66823-7", "isbn"),
                        c("ISBN-10", "8804668237", "isbn")) },
                new Object[] { "titolo", testoObbligatorio(255, "titolo") },
                new Object[] { "editore", List.of(c("di 121 caratteri", "x".repeat(121), "editore")) },
                new Object[] { "annoPubblicazione", List.of(c("1449", 1449, "annoPubblicazione"), c("2101", 2101, "annoPubblicazione"),
                        c("0", 0, "annoPubblicazione"), illeggibile("testo", "duemila")) },
                new Object[] { "genereId", List.of(c("assente", ASSENTE, "genereId"), c("zero", 0, "genereId"), c("negativo", -1, "genereId"),
                        c("65536", 65536, "genereId"), c("null", null, "genereId"), illeggibile("testo", "uno")) },
                new Object[] { "autoreIds", List.of(c("assente", ASSENTE, "autoreIds"), c("vuoto", List.of(), "autoreIds"),
                        c("con duplicati", List.of(1, 1), "autoreIds"), c("null", null, "autoreIds"), illeggibile("testo", "1")) });
        for (Object[] gruppo : gruppi) {
            @SuppressWarnings("unchecked")
            List<Caso> casi = (List<Caso>) gruppo[1];
            provaCorpo("EP-26", "POST", "/api/v1/titoli", bibliotecario, titolo(), (String) gruppo[0], casi);
            provaCorpo("EP-27", "PUT", "/api/v1/titoli/9999", bibliotecario, titolo(), (String) gruppo[0], casi);
        }
        // un elemento non positivo dell'elenco degli autori: il 400 c'e'; il nome del campo e' quello dell'elemento
        assertRichiestaNonValida(bibliotecario.post("/api/v1/titoli", Json.con(titolo(), "autoreIds", List.of(0))));
        assertRichiestaNonValida(bibliotecario.post("/api/v1/titoli", Json.con(titolo(), "autoreIds", java.util.Arrays.asList(1, null))));
    }

    @Test
    void copiaConCodiceDiInventarioNonValido() throws Exception {
        provaCorpo("EP-29", "POST", "/api/v1/titoli/9999/copie", bibliotecario, mappa("codiceInventario", "INV-9"), "codiceInventario",
                List.of(c("assente", ASSENTE, "codiceInventario"), c("vuoto", "", "codiceInventario"), c("di soli spazi", "   ", "codiceInventario"),
                        c("di 21 caratteri", "A".repeat(21), "codiceInventario"), c("con uno spazio", "INV 1", "codiceInventario"),
                        c("con un carattere di sottolineatura", "INV_1", "codiceInventario"),
                        c("con una barra", "INV/1", "codiceInventario"), c("con una lettera accentata", "INV-è", "codiceInventario")));
    }

    @Test
    void ricercheDelCatalogoConParametriNonValidi() throws Exception {
        provaParametri(visitatore, List.of(
                new String[] { "EP-20 q di 201 caratteri", "/api/v1/titoli?q=" + "a".repeat(201), "q" },
                new String[] { "EP-20 genereId zero", "/api/v1/titoli?criterio=GENERE&genereId=0", "genereId" },
                new String[] { "EP-20 genereId 65536", "/api/v1/titoli?criterio=GENERE&genereId=65536", "genereId" },
                new String[] { "EP-20 genereId non numerico", "/api/v1/titoli?criterio=GENERE&genereId=x", "genereId" },
                new String[] { "EP-20 pagina non numerica", "/api/v1/titoli?q=storia&pagina=x", "pagina" },
                new String[] { "EP-20 dimensione non numerica", "/api/v1/titoli?q=storia&dimensione=x", "dimensione" },
                new String[] { "EP-20 criterio sconosciuto", "/api/v1/titoli?q=storia&criterio=PREZZO", "criterio" },
                new String[] { "EP-20 ordinamento sconosciuto", "/api/v1/titoli?q=storia&ordina=prezzo", "ordina" }));
        provaParametri(bibliotecario, List.<String[]>of(
                new String[] { "EP-23 q di 81 caratteri", "/api/v1/autori?q=" + "a".repeat(81), "q" }));
        provaParametri(operatore, List.of(
                new String[] { "EP-31 codiceInventario di 21 caratteri", "/api/v1/copie?codiceInventario=" + "A".repeat(21), "codiceInventario" },
                new String[] { "EP-33 codiceInventario di 21 caratteri", "/api/v1/prestiti/aperti?codiceInventario=" + "A".repeat(21), "codiceInventario" },
                new String[] { "EP-33 codiceInventario di soli spazi", "/api/v1/prestiti/aperti?codiceInventario=   ", "codiceInventario" },
                new String[] { "EP-31 codiceInventario di soli spazi", "/api/v1/copie?codiceInventario=   ", "codiceInventario" }));
    }

    // ------------------------------------------------------------------ prestiti

    @Test
    void prestitiERestituzioniConDatiNonValidi() throws Exception {
        Map<String, Object> prestito = mappa("utenteId", 1, "codiceInventario", "INV-000003");
        provaCorpo("EP-32", "POST", "/api/v1/prestiti", operatore, prestito, "utenteId",
                List.of(c("assente", ASSENTE, "utenteId"), c("zero", 0, "utenteId"), c("negativo", -1, "utenteId"), c("null", null, "utenteId"),
                        illeggibile("testo", "uno")));
        provaCorpo("EP-32", "POST", "/api/v1/prestiti", operatore, prestito, "codiceInventario", testoObbligatorio(20, "codiceInventario"));
        Map<String, Object> restituzione = mappa("codiceInventario", "INV-000003", "ritiraCopia", false);
        provaCorpo("EP-34", "POST", "/api/v1/prestiti/restituzioni", operatore, restituzione, "codiceInventario",
                testoObbligatorio(20, "codiceInventario"));
        provaCorpo("EP-34", "POST", "/api/v1/prestiti/restituzioni", operatore, restituzione, "ritiraCopia",
                List.of(illeggibile("testo", "forse"), illeggibile("oggetto", Map.of())));
    }

    @Test
    void elenchiDeiPrestitiConParametriNonValidi() throws Exception {
        provaParametri(operatore, List.of(
                new String[] { "EP-35 utenteId zero", "/api/v1/prestiti?utenteId=0", "utenteId" },
                new String[] { "EP-35 utenteId non numerico", "/api/v1/prestiti?utenteId=x", "utenteId" },
                new String[] { "EP-35 pagina negativa", "/api/v1/prestiti?pagina=-1", "pagina" },
                new String[] { "EP-35 pagina non numerica", "/api/v1/prestiti?pagina=x", "pagina" },
                new String[] { "EP-35 dimensione zero", "/api/v1/prestiti?dimensione=0", "dimensione" },
                new String[] { "EP-35 stato sconosciuto", "/api/v1/prestiti?stato=CONCLUSI", "stato" }));
        provaParametri(utente, List.of(
                new String[] { "EP-36 pagina negativa", "/api/v1/me/prestiti?pagina=-1", "pagina" },
                new String[] { "EP-36 dimensione zero", "/api/v1/me/prestiti?dimensione=0", "dimensione" },
                new String[] { "EP-36 dimensione 101", "/api/v1/me/prestiti?dimensione=101", "dimensione" },
                new String[] { "EP-36 stato sconosciuto", "/api/v1/me/prestiti?stato=boh", "stato" }));
    }

    // ------------------------------------------------------------------ prenotazioni e spazi

    @Test
    void prenotazioneConDatiNonValidi() throws Exception {
        Map<String, Object> prenotazione = mappa("risorsaId", 1, "inizioFascia", "2030-01-07T10:00:00");
        provaCorpo("EP-40", "POST", "/api/v1/prenotazioni", utente, prenotazione, "risorsaId",
                List.of(c("assente", ASSENTE, "risorsaId"), c("zero", 0, "risorsaId"), c("negativo", -1, "risorsaId"),
                        c("32768", 32768, "risorsaId"), c("null", null, "risorsaId"), illeggibile("testo", "uno")));
        provaCorpo("EP-40", "POST", "/api/v1/prenotazioni", utente, prenotazione, "inizioFascia",
                List.of(c("assente", ASSENTE, "inizioFascia"), c("null", null, "inizioFascia"), illeggibile("testo 'ieri'", "ieri"),
                        illeggibile("mese 13", "2030-13-01T10:00:00"), illeggibile("solo la data", "2030-01-07"),
                        illeggibile("con il fuso", "2030-01-07T10:00:00+01:00x"), illeggibile("numero", 20300107)));
    }

    @Test
    void spaziERisorseConDatiNonValidi() throws Exception {
        Map<String, Object> spazio = mappa("nome", "Sala nuova", "tipo", "SALA_LETTURA");
        provaCorpo("EP-45", "POST", "/api/v1/spazi", admin, spazio, "nome", testoObbligatorio(60, "nome"));
        provaCorpo("EP-45", "POST", "/api/v1/spazi", admin, spazio, "tipo",
                List.of(c("assente", ASSENTE, "tipo"), c("null", null, "tipo"), illeggibile("sconosciuto", "SALA_VIDEO"),
                        illeggibile("in minuscolo", "sala_lettura")));
        provaCorpo("EP-46", "PUT", "/api/v1/spazi/9999", admin, mappa("nome", "Altro nome"), "nome", testoObbligatorio(60, "nome"));
        Map<String, Object> risorsa = mappa("codice", "Z99", "capienza", 1);
        List<Caso> codice = testoObbligatorio(20, "codice");
        List<Caso> capienza = List.of(c("assente", ASSENTE, "capienza"), c("zero", 0, "capienza"), c("negativa", -1, "capienza"),
                c("32768", 32768, "capienza"), c("null", null, "capienza"), illeggibile("testo", "x"));
        provaCorpo("EP-47", "POST", "/api/v1/spazi/9999/risorse", admin, risorsa, "codice", codice);
        provaCorpo("EP-47", "POST", "/api/v1/spazi/9999/risorse", admin, risorsa, "capienza", capienza);
        provaCorpo("EP-48", "PUT", "/api/v1/risorse/9999", admin, risorsa, "codice", codice);
        provaCorpo("EP-48", "PUT", "/api/v1/risorse/9999", admin, risorsa, "capienza", capienza);
    }

    @Test
    void disponibilitaEElenchiDelleprenotazioniConParametriNonValidi() throws Exception {
        provaParametri(visitatore, List.of(
                new String[] { "EP-38 spazioId zero", "/api/v1/disponibilita/fasce?spazioId=0&data=2030-01-07", "spazioId" },
                new String[] { "EP-38 spazioId negativo", "/api/v1/disponibilita/fasce?spazioId=-1&data=2030-01-07", "spazioId" },
                new String[] { "EP-38 spazioId non numerico", "/api/v1/disponibilita/fasce?spazioId=x&data=2030-01-07", "spazioId" },
                new String[] { "EP-38 data con il mese 13", "/api/v1/disponibilita/fasce?spazioId=1&data=2030-13-01", "data" },
                new String[] { "EP-38 data con l'ora", "/api/v1/disponibilita/fasce?spazioId=1&data=2030-01-07T10:00:00", "data" },
                new String[] { "EP-38 spazio inesistente e data non valida: vince il 400", "/api/v1/disponibilita/fasce?spazioId=99999&data=ieri", "data" },
                new String[] { "EP-39 spazioId zero", "/api/v1/disponibilita/risorse?spazioId=0&inizioFascia=2030-01-07T10:00:00", "spazioId" },
                new String[] { "EP-39 spazioId non numerico", "/api/v1/disponibilita/risorse?spazioId=x&inizioFascia=2030-01-07T10:00:00", "spazioId" },
                new String[] { "EP-39 inizioFascia solo data", "/api/v1/disponibilita/risorse?spazioId=1&inizioFascia=2030-01-07", "inizioFascia" },
                new String[] { "EP-39 spazio inesistente e fascia non valida: vince il 400", "/api/v1/disponibilita/risorse?spazioId=99999&inizioFascia=ieri",
                        "inizioFascia" }));
        provaParametri(utente, List.of(
                new String[] { "EP-41 pagina negativa", "/api/v1/me/prenotazioni?pagina=-1", "pagina" },
                new String[] { "EP-41 dimensione 101", "/api/v1/me/prenotazioni?dimensione=101", "dimensione" },
                new String[] { "EP-41 dimensione zero", "/api/v1/me/prenotazioni?dimensione=0", "dimensione" },
                new String[] { "EP-41 da con il giorno 30 di febbraio", "/api/v1/me/prenotazioni?da=2030-02-30", "da" },
                new String[] { "EP-41 a non e' una data", "/api/v1/me/prenotazioni?a=ieri", "a" },
                new String[] { "EP-41 stato sconosciuto", "/api/v1/me/prenotazioni?stato=boh", "stato" }));
        provaParametri(operatore, List.of(
                new String[] { "EP-43 data assente", "/api/v1/prenotazioni", "data" },
                new String[] { "EP-43 data con il giorno 30 di febbraio", "/api/v1/prenotazioni?data=2030-02-30", "data" },
                new String[] { "EP-43 spazioId zero", "/api/v1/prenotazioni?data=2030-01-07&spazioId=0", "spazioId" },
                new String[] { "EP-43 utenteId negativo", "/api/v1/prenotazioni?data=2030-01-07&utenteId=-1", "utenteId" },
                new String[] { "EP-43 pagina negativa", "/api/v1/prenotazioni?data=2030-01-07&pagina=-1", "pagina" },
                new String[] { "EP-43 dimensione 101", "/api/v1/prenotazioni?data=2030-01-07&dimensione=101", "dimensione" },
                new String[] { "EP-43 dimensione zero", "/api/v1/prenotazioni?data=2030-01-07&dimensione=0", "dimensione" },
                new String[] { "EP-43 stato sconosciuto", "/api/v1/prenotazioni?data=2030-01-07&stato=boh", "stato" }));
    }

    // ------------------------------------------------------------------ report

    @Test
    void iReportConUnPeriodoNonValidoNominanoIlCampoGiusto() throws Exception {
        List<String[]> casi = new ArrayList<>();
        for (String ep : List.of("prestiti-per-mese", "occupazione", "mancata-presentazione", "titoli-piu-prestati", "nuove-iscrizioni")) {
            String base = "/api/v1/report/" + ep;
            casi.add(new String[] { ep + " da non e' una data", base + "?da=ieri", "da" });
            casi.add(new String[] { ep + " da con il giorno 30 di febbraio", base + "?da=2026-02-30", "da" });
            casi.add(new String[] { ep + " a non e' una data", base + "?a=domani", "a" });
            casi.add(new String[] { ep + " a con il mese 13", base + "?a=2026-13-01", "a" });
            casi.add(new String[] { ep + " da successiva ad a", base + "?da=2026-05-02&a=2026-05-01", "a" });
            casi.add(new String[] { ep + " periodo di oltre cinque anni", base + "?da=2020-01-01&a=2026-01-01", "a" });
        }
        provaParametri(admin, casi);
        assertThat(casi).hasSize(30);
    }

    // ------------------------------------------------------------------ API-07: il 400 di formato vince su 404 e 409

    @Test
    void unCorpoNonValidoVinceSuUnaRisorsaInesistenteESuUnConflitto() throws Exception {
        String isbnEsistente = jdbc.queryForObject("SELECT isbn FROM titolo WHERE isbn IS NOT NULL LIMIT 1", String.class);
        String spazioEsistente = jdbc.queryForObject("SELECT nome FROM spazio LIMIT 1", String.class);
        // EP-26: titolo vuoto, genere e autore inesistenti, ISBN gia' usato
        assertRichiestaNonValida("EP-26", bibliotecario.post("/api/v1/titoli", Json.oggetto("isbn", isbnEsistente, "titolo", "",
                "genereId", 99999, "autoreIds", List.of(99999))), "titolo");
        // EP-32: utente inesistente e codice di inventario vuoto
        assertRichiestaNonValida("EP-32", operatore.post("/api/v1/prestiti", Json.oggetto("utenteId", 99999, "codiceInventario", "")),
                "codiceInventario");
        // EP-40: risorsa inesistente e fascia assente
        assertRichiestaNonValida("EP-40", utente.post("/api/v1/prenotazioni", Json.oggetto("risorsaId", 30000)), "inizioFascia");
        // EP-45: nome gia' usato e tipo assente
        assertRichiestaNonValida("EP-45", admin.post("/api/v1/spazi", Json.oggetto("nome", spazioEsistente)), "tipo");
        // EP-47: spazio inesistente, codice gia' usato e capienza zero
        assertRichiestaNonValida("EP-47", admin.post("/api/v1/spazi/9999/risorse", Json.oggetto("codice", "L01", "capienza", 0)), "capienza");
        // EP-48: risorsa inesistente e capienza zero
        assertRichiestaNonValida("EP-48", admin.put("/api/v1/risorse/9999", Json.oggetto("codice", "L01", "capienza", 0)), "capienza");
        // EP-38 e EP-39: spazio inesistente e data o fascia non valida
        assertRichiestaNonValida("EP-38", visitatore.get("/api/v1/disponibilita/fasce?spazioId=99999&data=2030-02-30"), "data");
        assertRichiestaNonValida("EP-39", visitatore.get("/api/v1/disponibilita/risorse?spazioId=99999&inizioFascia=2030-01-07"), "inizioFascia");
    }
}
