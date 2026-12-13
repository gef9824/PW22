package it.biblioteca.tesseramento;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.assertRichiestaNonValida;
import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.lista;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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

import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.Json;
import it.biblioteca.test.ScriptSql;

/**
 * EP-05…EP-13 via HTTP (V-19): preiscrizione, ricerca e scheda degli utenti, registrazione allo sportello, correzione dei
 * dati, attivazione e rinnovo della tessera, profilo. Ogni richiesta valida con la forma della risposta di 2.4 §2.4.3 e
 * ogni errore di 2.4 con stato, codice e, per i 400, i nomi dei campi. I servizi sono provati anche da
 * {@code ServiziTesseramentoTest}: qui si prova il contratto HTTP.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class UtentiHttpTest {

    /** Dati anagrafici validi e non presenti nei dati dimostrativi. */
    static final Map<String, Object> NUOVO = Map.of("nome", "Mario", "cognome", "Verdi", "dataNascita", "1990-04-12",
            "codiceFiscale", "VRDMRA90D12H501X", "email", "mario.verdi@example.it");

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

    private ClienteHttp operatore;
    private ClienteHttp ferrari;
    private ClienteHttp anonimo;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        operatore = AccessiDiProva.come(mvc, jdbc, servizioToken, "Marino");
        ferrari = AccessiDiProva.come(mvc, jdbc, servizioToken, "Ferrari");
        anonimo = new ClienteHttp(mvc).visitaPaginaPubblica();
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private LocalDate oggi() {
        return LocalDate.now(clock);
    }

    /** I dati di {@link #NUOVO} (con la password, per la preiscrizione) con un campo sostituito o tolto. */
    static String corpoNuovo(boolean conPassword, String campo, Object valore) {
        Map<String, Object> m = new LinkedHashMap<>(NUOVO);
        if (conPassword) {
            m.put("password", "una-password-1");
        }
        if (campo != null) {
            m.put(campo, valore);
        }
        List<Object> coppie = new ArrayList<>();
        m.forEach((k, v) -> {
            coppie.add(k);
            coppie.add(v);
        });
        return Json.oggetto(coppie.toArray());
    }

    /** Casi di dati non validi comuni a EP-05, EP-08, EP-09: {descrizione, campo, valore, campo atteso nel 400}. */
    static List<Object[]> anagraficaNonValida() {
        String lungo = "x".repeat(61);
        return List.of(
                new Object[] { "nome assente", "nome", Json.ASSENTE, "nome" },
                new Object[] { "nome vuoto", "nome", "", "nome" },
                new Object[] { "nome di soli spazi", "nome", "   ", "nome" },
                new Object[] { "nome di 61 caratteri", "nome", lungo, "nome" },
                new Object[] { "cognome assente", "cognome", Json.ASSENTE, "cognome" },
                new Object[] { "cognome di soli spazi", "cognome", "  ", "cognome" },
                new Object[] { "cognome di 61 caratteri", "cognome", lungo, "cognome" },
                new Object[] { "data di nascita assente", "dataNascita", Json.ASSENTE, "dataNascita" },
                new Object[] { "data di nascita nel futuro", "dataNascita", "2999-01-01", "dataNascita" },
                new Object[] { "data di nascita prima del 1900", "dataNascita", "1899-12-31", "dataNascita" },
                new Object[] { "codice fiscale assente", "codiceFiscale", Json.ASSENTE, "codiceFiscale" },
                new Object[] { "codice fiscale di 15 caratteri", "codiceFiscale", "VRDMRA90D12H501", "codiceFiscale" },
                new Object[] { "codice fiscale con un simbolo", "codiceFiscale", "VRDMRA90D12H50!X", "codiceFiscale" },
                new Object[] { "email assente", "email", Json.ASSENTE, "email" },
                new Object[] { "email senza chiocciola", "email", "mario.verdi.example.it", "email" },
                new Object[] { "email senza dominio", "email", "mario@", "email" },
                new Object[] { "email di 255 caratteri", "email", "a".repeat(250) + "@b.it", "email" });
    }

    /** Casi in cui il corpo non si legge: 400 senza nomi di campo. */
    static List<Object[]> corpiIllegibili() {
        return List.of(
                new Object[] { "JSON malformato", "{" },
                new Object[] { "testo che non e' JSON", "non e' json" },
                new Object[] { "data in formato GG/MM/AAAA", corpoNuovo(false, "dataNascita", "12/04/1990") },
                new Object[] { "data di nascita di tipo booleano", corpoNuovo(false, "dataNascita", true) },
                new Object[] { "nome di tipo oggetto", "{\"nome\":{\"a\":1}}" });
    }

    // ------------------------------------------------------------------ EP-05

    @Test
    void laPreiscrizioneCreaUnUtenteConTesseraInAttesa() throws Exception {
        MvcResult r = anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, null, null));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        assertThat(r.getResponse().getHeader("Location")).as("EP-05 non ha una risorsa leggibile").isNull();
        int id = Integer.parseInt(campo(r, "$.utenteId"));
        assertThat(campo(r, "$.tessera.situazione")).isEqualTo("IN_ATTESA");
        assertThat(campo(r, "$.tessera.dataPrimaAttivazione")).isEqualTo("null");
        assertThat(campo(r, "$.tessera.dataScadenza")).isEqualTo("null");
        assertThat(corpo(r)).as("nessuna password nella risposta").doesNotContain("una-password-1").doesNotContain("password");
        assertThat(jdbc.queryForObject("SELECT cambio_password_richiesto FROM utente WHERE id = ?", Boolean.class, id))
                .as("la password la sceglie l'utente").isFalse();
        assertThat(jdbc.queryForList("SELECT r.nome FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id WHERE ur.utente_id = ?",
                String.class, id)).containsExactly("UTENTE");
    }

    @Test
    void laPreiscrizioneConDatiNonValidiDa400ConINomiDeiCampi() throws Exception {
        for (Object[] caso : anagraficaNonValida()) {
            assertRichiestaNonValida((String) caso[0], anonimo.post("/api/v1/preiscrizioni",
                    corpoNuovo(true, (String) caso[1], caso[2])), (String) caso[3]);
        }
        assertRichiestaNonValida("password assente", anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "password", Json.ASSENTE)),
                "password");
        assertRichiestaNonValida("password di 7 caratteri", anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "password", "abc1234")),
                "password");
        assertRichiestaNonValida("password di 73 byte", anonimo.post("/api/v1/preiscrizioni",
                corpoNuovo(true, "password", "x".repeat(73))), "password");
        assertRichiestaNonValida("corpo vuoto", anonimo.post("/api/v1/preiscrizioni", "{}"), "nome", "cognome", "dataNascita",
                "codiceFiscale", "email", "password");
        assertRichiestaNonValida("nessun corpo", anonimo.post("/api/v1/preiscrizioni", ""));
        for (Object[] caso : corpiIllegibili()) {
            assertRichiestaNonValida((String) caso[0], anonimo.post("/api/v1/preiscrizioni", (String) caso[1]));
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM utente WHERE email LIKE 'mario.verdi%'", Integer.class))
                .as("nessun utente creato dai rifiuti").isZero();
    }

    @Test
    @DisplayName("La preiscrizione rifiuta codice fiscale ed email già registrati, controllando prima il codice fiscale")
    void preiscrizioneRifiutaDuplicatiPrimaIlCodiceFiscale() throws Exception {
        String cfEsistente = "DEMOUTE000000001";
        String emailEsistente = "giulia.ferrari@utenti.example";
        assertErrore(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "codiceFiscale", cfEsistente)), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "codiceFiscale", "demoute000000001")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "email", emailEsistente)), 409, "EMAIL_GIA_REGISTRATA");
        assertErrore(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "email", emailEsistente.toUpperCase())), 409,
                "EMAIL_GIA_REGISTRATA");
        // un account del personale occupa gli stessi valori (RB-03)
        assertErrore(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "email", "anna.moretti@biblioteca.example")), 409,
                "EMAIL_GIA_REGISTRATA");
        // sbagliati entrambi: si segnala il codice fiscale (ordine delle schede di 2.4)
        Map<String, Object> m = new LinkedHashMap<>(NUOVO);
        m.put("codiceFiscale", cfEsistente);
        m.put("email", emailEsistente);
        m.put("password", "una-password-1");
        List<Object> coppie = new ArrayList<>();
        m.forEach((k, v) -> {
            coppie.add(k);
            coppie.add(v);
        });
        assertErrore(anonimo.post("/api/v1/preiscrizioni", Json.oggetto(coppie.toArray())), 409, "CODICE_FISCALE_GIA_REGISTRATO");
        // l'ordine API-07: un corpo non valido vince sul conflitto
        assertRichiestaNonValida(anonimo.post("/api/v1/preiscrizioni", corpoNuovo(true, "email", "non-una-email")), "email");
        assertRichiestaNonValida(anonimo.post("/api/v1/preiscrizioni", Json.oggetto("nome", "", "codiceFiscale", cfEsistente,
                "cognome", "X", "dataNascita", "1990-01-01", "email", emailEsistente, "password", "una-password-1")), "nome");
    }

    // ------------------------------------------------------------------ EP-06

    @Test
    @DisplayName("La ricerca degli utenti trova per cognome, codice fiscale ed email e ha la forma della pagina")
    void ricercaUtentiPerCognomeCodiceFiscaleEEmail() throws Exception {
        MvcResult r = operatore.get("/api/v1/utenti?q=Ferrari");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.totaleElementi")).isEqualTo("1");
        assertThat(campo(r, "$.pagina")).isEqualTo("0");
        assertThat(campo(r, "$.dimensione")).isEqualTo("20");
        assertThat(campo(r, "$.totalePagine")).isEqualTo("1");
        assertThat(campo(r, "$.contenuto[0].id")).isEqualTo(String.valueOf(utente("Ferrari")));
        assertThat(campo(r, "$.contenuto[0].nome")).isEqualTo("Giulia");
        assertThat(campo(r, "$.contenuto[0].cognome")).isEqualTo("Ferrari");
        assertThat(campo(r, "$.contenuto[0].codiceFiscale")).isEqualTo("DEMOUTE000000001");
        assertThat(campo(r, "$.contenuto[0].email")).isEqualTo("giulia.ferrari@utenti.example");
        assertThat(campo(r, "$.contenuto[0].tessera.situazione")).isEqualTo("VALIDA");
        assertThat(corpo(r)).as("nessun dato oltre i minimi").doesNotContain("passwordHash").doesNotContain("dataNascita");

        assertThat(lista(operatore.get("/api/v1/utenti?q=DEMOUTE000000002"), "$.contenuto[*].cognome")).containsExactly("Esposito");
        assertThat(lista(operatore.get("/api/v1/utenti?q=demoute000000002"), "$.contenuto[*].cognome")).containsExactly("Esposito");
        assertThat(lista(operatore.get("/api/v1/utenti?q=sara.romano@utenti.example"), "$.contenuto[*].cognome"))
                .containsExactly("Romano");
        assertThat(lista(operatore.get("/api/v1/utenti?q=Ro"), "$.contenuto[*].cognome")).containsExactly("Romano");
        assertThat(lista(operatore.get("/api/v1/utenti?q=Moretti"), "$.contenuto")).as("il personale non e' un utente").isEmpty();
        assertThat(campo(operatore.get("/api/v1/utenti?q=Zzz"), "$.totaleElementi")).isEqualTo("0");
        assertThat(campo(operatore.get("/api/v1/utenti?q=Co&dimensione=1&pagina=1"), "$.pagina")).isEqualTo("1");
    }

    @Test
    @DisplayName("La ricerca degli utenti con parametri non validi dà 400 con il nome del parametro")
    void ricercaUtentiConParametriNonValidiDa400() throws Exception {
        assertRichiestaNonValida("q assente", operatore.get("/api/v1/utenti"), "q");
        assertRichiestaNonValida("q vuoto", operatore.get("/api/v1/utenti?q="), "q");
        assertRichiestaNonValida("q di soli spazi", operatore.get("/api/v1/utenti?q=   "), "q");
        assertRichiestaNonValida("q di un carattere", operatore.get("/api/v1/utenti?q=a"), "q");
        assertRichiestaNonValida("q di 255 caratteri", operatore.get("/api/v1/utenti?q=" + "a".repeat(255)), "q");
        assertRichiestaNonValida("pagina negativa", operatore.get("/api/v1/utenti?q=Ro&pagina=-1"), "pagina");
        assertRichiestaNonValida("pagina non numerica", operatore.get("/api/v1/utenti?q=Ro&pagina=abc"), "pagina");
        assertRichiestaNonValida("dimensione zero", operatore.get("/api/v1/utenti?q=Ro&dimensione=0"), "dimensione");
        assertRichiestaNonValida("dimensione 101", operatore.get("/api/v1/utenti?q=Ro&dimensione=101"), "dimensione");
        assertRichiestaNonValida("dimensione non numerica", operatore.get("/api/v1/utenti?q=Ro&dimensione=molti"), "dimensione");
    }

    // ------------------------------------------------------------------ EP-07

    @Test
    void laSchedaDiUnUtenteMostraTesseraPrestitiEBlocco() throws Exception {
        MvcResult r = operatore.get("/api/v1/utenti/" + utente("Ferrari"));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.id")).isEqualTo(String.valueOf(utente("Ferrari")));
        assertThat(campo(r, "$.nome")).isEqualTo("Giulia");
        assertThat(campo(r, "$.cognome")).isEqualTo("Ferrari");
        assertThat(campo(r, "$.dataNascita")).isEqualTo("1990-02-10");
        assertThat(campo(r, "$.codiceFiscale")).isEqualTo("DEMOUTE000000001");
        assertThat(campo(r, "$.email")).isEqualTo("giulia.ferrari@utenti.example");
        assertThat(lista(r, "$.ruoli")).containsExactly("UTENTE");
        assertThat(campo(r, "$.attivo")).isEqualTo("true");
        assertThat(campo(r, "$.tessera.situazione")).isEqualTo("VALIDA");
        assertThat(campo(r, "$.tessera.dataPrimaAttivazione")).isEqualTo(oggi().minusDays(200).toString());
        assertThat(campo(r, "$.prestitiAperti")).isEqualTo("1");
        assertThat(campo(r, "$.bloccatoPerRitardo")).isEqualTo("false");
        assertThat(corpo(r)).doesNotContain("passwordHash").doesNotContain("password");

        MvcResult bloccata = operatore.get("/api/v1/utenti/" + utente("Ricci"));
        assertThat(campo(bloccata, "$.bloccatoPerRitardo")).isEqualTo("true");
        assertThat(campo(operatore.get("/api/v1/utenti/" + utente("Gallo")), "$.tessera.situazione")).isEqualTo("SCADUTA");
        assertThat(campo(operatore.get("/api/v1/utenti/" + utente("Greco")), "$.tessera.situazione")).isEqualTo("IN_ATTESA");
    }

    @Test
    @DisplayName("La scheda di un utente inesistente o di un account senza ruolo UTENTE dà 404")
    void schedaDiUnNonUtenteDa404() throws Exception {
        assertErrore(operatore.get("/api/v1/utenti/99999"), 404, "UTENTE_NON_TROVATO");
        assertErrore("personale senza ruolo UTENTE", operatore.get("/api/v1/utenti/" + utente("Moretti")), 404, "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", operatore.get("/api/v1/utenti/abc"), "id");
    }

    // ------------------------------------------------------------------ EP-08

    @Test
    @DisplayName("La registrazione allo sportello crea l'utente con tessera attiva e password provvisoria")
    void registrazioneSportelloCreaUtenteConTesseraAttiva() throws Exception {
        MvcResult r = operatore.post("/api/v1/utenti", corpoNuovo(false, null, null));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        int id = Integer.parseInt(campo(r, "$.utente.id"));
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/utenti/" + id);
        assertThat(campo(r, "$.utente.nome")).isEqualTo("Mario");
        assertThat(campo(r, "$.utente.codiceFiscale")).isEqualTo("VRDMRA90D12H501X");
        assertThat(lista(r, "$.utente.ruoli")).containsExactly("UTENTE");
        assertThat(campo(r, "$.utente.attivo")).isEqualTo("true");
        assertThat(campo(r, "$.utente.tessera.situazione")).isEqualTo("VALIDA");
        assertThat(campo(r, "$.utente.tessera.dataPrimaAttivazione")).isEqualTo(oggi().toString());
        assertThat(campo(r, "$.utente.tessera.dataScadenza")).isEqualTo(oggi().plusMonths(12).toString());
        assertThat(campo(r, "$.utente.prestitiAperti")).isEqualTo("0");
        assertThat(campo(r, "$.passwordProvvisoria")).as("la password provvisoria compare solo qui").hasSizeGreaterThanOrEqualTo(8);
        assertThat(jdbc.queryForObject("SELECT cambio_password_richiesto FROM utente WHERE id = ?", Boolean.class, id)).isTrue();
        // il codice fiscale si normalizza (maiuscole, spazi): lo stesso utente non si registra due volte
        assertErrore(operatore.post("/api/v1/utenti", corpoNuovo(false, "codiceFiscale", " vrdmra90d12h501x ")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
    }

    @Test
    void laRegistrazioneConDatiNonValidiDa400ConINomiDeiCampi() throws Exception {
        for (Object[] caso : anagraficaNonValida()) {
            assertRichiestaNonValida((String) caso[0], operatore.post("/api/v1/utenti",
                    corpoNuovo(false, (String) caso[1], caso[2])), (String) caso[3]);
        }
        assertRichiestaNonValida("corpo vuoto", operatore.post("/api/v1/utenti", "{}"), "nome", "cognome", "dataNascita",
                "codiceFiscale", "email");
        assertRichiestaNonValida("nessun corpo", operatore.post("/api/v1/utenti", ""));
        for (Object[] caso : corpiIllegibili()) {
            assertRichiestaNonValida((String) caso[0], operatore.post("/api/v1/utenti", (String) caso[1]));
        }
    }

    @Test
    void laRegistrazioneRifiutaCodiceFiscaleEEmailGiaRegistrati() throws Exception {
        assertErrore(operatore.post("/api/v1/utenti", corpoNuovo(false, "codiceFiscale", "DEMOUTE000000001")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(operatore.post("/api/v1/utenti", corpoNuovo(false, "codiceFiscale", "DEMOADM000000001")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(operatore.post("/api/v1/utenti", corpoNuovo(false, "email", "Giulia.Ferrari@Utenti.Example")), 409,
                "EMAIL_GIA_REGISTRATA");
        assertErrore(operatore.post("/api/v1/utenti", corpoNuovo(false, "email", "anna.moretti@biblioteca.example")), 409,
                "EMAIL_GIA_REGISTRATA");
        // un corpo non valido vince sul conflitto (API-07)
        assertRichiestaNonValida(operatore.post("/api/v1/utenti", corpoNuovo(false, "nome", "")), "nome");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM utente WHERE cognome = 'Verdi'", Integer.class)).isZero();
    }

    // ------------------------------------------------------------------ EP-09

    @Test
    @DisplayName("La correzione sostituisce tutti i campi anagrafici e si può ripetere con gli stessi dati")
    void correzioneSostituisceTuttiICampiAnagrafici() throws Exception {
        int id = utente("Fontana");
        MvcResult r = operatore.put("/api/v1/utenti/" + id, corpoNuovo(false, null, null));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.id")).isEqualTo(String.valueOf(id));
        assertThat(campo(r, "$.nome")).isEqualTo("Mario");
        assertThat(campo(r, "$.cognome")).isEqualTo("Verdi");
        assertThat(campo(r, "$.dataNascita")).isEqualTo("1990-04-12");
        assertThat(campo(r, "$.codiceFiscale")).isEqualTo("VRDMRA90D12H501X");
        assertThat(campo(r, "$.email")).isEqualTo("mario.verdi@example.it");
        assertThat(campo(r, "$.tessera.situazione")).as("la tessera non cambia").isEqualTo("VALIDA");
        assertThat(jdbc.queryForObject("SELECT email FROM utente WHERE id = ?", String.class, id)).isEqualTo("mario.verdi@example.it");
        // gli stessi dati su sé stesso non sono un conflitto
        assertThat(stato(operatore.put("/api/v1/utenti/" + id, corpoNuovo(false, null, null)))).isEqualTo(200);
    }

    @Test
    void laCorrezioneControllaIFormatiLaRisorsaEGliAltriUtenti() throws Exception {
        int id = utente("Fontana");
        for (Object[] caso : anagraficaNonValida()) {
            assertRichiestaNonValida((String) caso[0], operatore.put("/api/v1/utenti/" + id,
                    corpoNuovo(false, (String) caso[1], caso[2])), (String) caso[3]);
        }
        assertRichiestaNonValida("corpo vuoto", operatore.put("/api/v1/utenti/" + id, "{}"), "nome", "cognome", "dataNascita",
                "codiceFiscale", "email");
        for (Object[] caso : corpiIllegibili()) {
            assertRichiestaNonValida((String) caso[0], operatore.put("/api/v1/utenti/" + id, (String) caso[1]));
        }
        assertRichiestaNonValida("id non numerico", operatore.put("/api/v1/utenti/abc", corpoNuovo(false, null, null)), "id");

        assertErrore(operatore.put("/api/v1/utenti/99999", corpoNuovo(false, null, null)), 404, "UTENTE_NON_TROVATO");
        assertErrore("personale senza ruolo UTENTE", operatore.put("/api/v1/utenti/" + utente("Moretti"), corpoNuovo(false, null, null)),
                404, "UTENTE_NON_TROVATO");
        assertErrore(operatore.put("/api/v1/utenti/" + id, corpoNuovo(false, "codiceFiscale", "DEMOUTE000000001")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(operatore.put("/api/v1/utenti/" + id, corpoNuovo(false, "email", "giulia.ferrari@utenti.example")), 409,
                "EMAIL_GIA_REGISTRATA");
        // API-07: un corpo non valido su un utente inesistente da 400, non 404; un conflitto su un utente inesistente da 404
        assertRichiestaNonValida(operatore.put("/api/v1/utenti/99999", corpoNuovo(false, "nome", "")), "nome");
        assertErrore(operatore.put("/api/v1/utenti/99999", corpoNuovo(false, "codiceFiscale", "DEMOUTE000000001")), 404,
                "UTENTE_NON_TROVATO");
        assertThat(jdbc.queryForObject("SELECT nome FROM utente WHERE id = ?", String.class, id)).as("i rifiuti non cambiano nulla")
                .isEqualTo("Simone");
    }

    // ------------------------------------------------------------------ EP-10, EP-11

    @Test
    void l_attivazioneDellaTesseraInAttesaDaTesseraValidaPerDodiciMesi() throws Exception {
        int greco = utente("Greco");
        MvcResult r = operatore.post("/api/v1/utenti/" + greco + "/tessera/attivazione");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.situazione")).isEqualTo("VALIDA");
        assertThat(campo(r, "$.dataPrimaAttivazione")).isEqualTo(oggi().toString());
        assertThat(campo(r, "$.dataScadenza")).isEqualTo(oggi().plusMonths(12).toString());
        assertThat(campo(operatore.get("/api/v1/utenti/" + greco), "$.tessera.situazione")).isEqualTo("VALIDA");
    }

    @Test
    void l_attivazioneRifiutaTesseraGiaAttivaUtenteInesistenteEAccountSenzaRuoloUtente() throws Exception {
        assertErrore("tessera valida", operatore.post("/api/v1/utenti/" + utente("Ferrari") + "/tessera/attivazione"), 409,
                "TESSERA_GIA_ATTIVA");
        assertErrore("tessera scaduta (e' gia' attiva)", operatore.post("/api/v1/utenti/" + utente("Gallo") + "/tessera/attivazione"),
                409, "TESSERA_GIA_ATTIVA");
        int greco = utente("Greco");
        assertThat(stato(operatore.post("/api/v1/utenti/" + greco + "/tessera/attivazione"))).isEqualTo(200);
        assertErrore("seconda attivazione", operatore.post("/api/v1/utenti/" + greco + "/tessera/attivazione"), 409,
                "TESSERA_GIA_ATTIVA");
        assertErrore(operatore.post("/api/v1/utenti/99999/tessera/attivazione"), 404, "UTENTE_NON_TROVATO");
        assertErrore("personale senza ruolo UTENTE", operatore.post("/api/v1/utenti/" + utente("Moretti") + "/tessera/attivazione"), 404,
                "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", operatore.post("/api/v1/utenti/abc/tessera/attivazione"), "id");
    }

    @Test
    @DisplayName("Il rinnovo somma i giorni residui se la tessera è valida e riparte da oggi se è scaduta")
    void rinnovoSommaIResiduiORiparteDaOggi() throws Exception {
        int ferrari = utente("Ferrari");
        LocalDate scadenzaPrima = LocalDate.parse(campo(operatore.get("/api/v1/utenti/" + ferrari), "$.tessera.dataScadenza"));
        MvcResult valida = operatore.post("/api/v1/utenti/" + ferrari + "/tessera/rinnovo");
        assertThat(stato(valida)).as(corpo(valida)).isEqualTo(200);
        assertThat(campo(valida, "$.situazione")).isEqualTo("VALIDA");
        assertThat(campo(valida, "$.dataScadenza")).as("valida: i giorni residui non si perdono").isEqualTo(scadenzaPrima.plusMonths(12).toString());
        assertThat(campo(valida, "$.dataPrimaAttivazione")).isEqualTo(oggi().minusDays(200).toString());

        MvcResult scaduta = operatore.post("/api/v1/utenti/" + utente("Gallo") + "/tessera/rinnovo");
        assertThat(stato(scaduta)).as(corpo(scaduta)).isEqualTo(200);
        assertThat(campo(scaduta, "$.situazione")).isEqualTo("VALIDA");
        assertThat(campo(scaduta, "$.dataScadenza")).as("scaduta: parte da oggi").isEqualTo(oggi().plusMonths(12).toString());
    }

    @Test
    @DisplayName("Il rinnovo rifiuta tessera in attesa, utente inesistente e account senza ruolo UTENTE")
    void rinnovoRifiutatoNeiCasiNonAmmessi() throws Exception {
        assertErrore("tessera in attesa", operatore.post("/api/v1/utenti/" + utente("Greco") + "/tessera/rinnovo"), 409,
                "RINNOVO_NON_CONSENTITO");
        assertErrore(operatore.post("/api/v1/utenti/99999/tessera/rinnovo"), 404, "UTENTE_NON_TROVATO");
        assertErrore("personale senza ruolo UTENTE", operatore.post("/api/v1/utenti/" + utente("Moretti") + "/tessera/rinnovo"), 404,
                "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", operatore.post("/api/v1/utenti/abc/tessera/rinnovo"), "id");
    }

    // ------------------------------------------------------------------ EP-12, EP-13

    @Test
    void ilProprioProfiloHaAnagraficaETesseraESenzaPasswordHash() throws Exception {
        MvcResult r = ferrari.get("/api/v1/me/profilo");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.id")).isEqualTo(String.valueOf(utente("Ferrari")));
        assertThat(campo(r, "$.nome")).isEqualTo("Giulia");
        assertThat(campo(r, "$.cognome")).isEqualTo("Ferrari");
        assertThat(campo(r, "$.dataNascita")).isEqualTo("1990-02-10");
        assertThat(campo(r, "$.codiceFiscale")).isEqualTo("DEMOUTE000000001");
        assertThat(campo(r, "$.email")).isEqualTo("giulia.ferrari@utenti.example");
        assertThat(campo(r, "$.tessera.situazione")).isEqualTo("VALIDA");
        assertThat(corpo(r)).doesNotContain("passwordHash").doesNotContain("password");
        // con la tessera scaduta il profilo resta consultabile
        ClienteHttp gallo = AccessiDiProva.come(mvc, jdbc, servizioToken, "Gallo");
        assertThat(campo(gallo.get("/api/v1/me/profilo"), "$.tessera.situazione")).isEqualTo("SCADUTA");
    }

    @Test
    void ilProfiloCambiaSoloLEmailEUnaEmailGiaUsataDa409() throws Exception {
        MvcResult r = ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "giulia.nuova@utenti.example"));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.email")).isEqualTo("giulia.nuova@utenti.example");
        assertThat(campo(r, "$.cognome")).isEqualTo("Ferrari");
        assertThat(jdbc.queryForObject("SELECT email FROM utente WHERE id = ?", String.class, utente("Ferrari")))
                .isEqualTo("giulia.nuova@utenti.example");
        assertThat(stato(ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "GIULIA.NUOVA@utenti.example"))))
                .as("la propria email, anche con altre maiuscole, non e' un conflitto").isEqualTo(200);

        assertErrore(ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "marco.esposito@utenti.example")), 409,
                "EMAIL_GIA_REGISTRATA");
        assertErrore(ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "MARCO.ESPOSITO@utenti.example")), 409,
                "EMAIL_GIA_REGISTRATA");
        assertErrore("email di un account del personale", ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "anna.moretti@biblioteca.example")),
                409, "EMAIL_GIA_REGISTRATA");
    }

    @Test
    void ilProfiloConUnaEmailNonValidaDa400ConIlCampo() throws Exception {
        assertRichiestaNonValida("corpo vuoto", ferrari.put("/api/v1/me/profilo", "{}"), "email");
        assertRichiestaNonValida("email assente", ferrari.put("/api/v1/me/profilo", Json.oggetto("nome", "X")), "email");
        assertRichiestaNonValida("email vuota", ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "")), "email");
        assertRichiestaNonValida("email senza chiocciola", ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "giulia")), "email");
        assertRichiestaNonValida("email di 255 caratteri", ferrari.put("/api/v1/me/profilo", Json.oggetto("email", "a".repeat(250) + "@b.it")),
                "email");
        assertRichiestaNonValida("JSON malformato", ferrari.put("/api/v1/me/profilo", "{"));
        assertThat(jdbc.queryForObject("SELECT email FROM utente WHERE id = ?", String.class, utente("Ferrari")))
                .isEqualTo("giulia.ferrari@utenti.example");
    }

    // ------------------------------------------------------------------ ordine dei controlli del servizio (API-07)

    @Test
    void conIlCodiceFiscaleEL_emailGiaRegistratiSiSegnalaSempreIlCodiceFiscale() throws Exception {
        String cf = "DEMOUTE000000001";
        String email = "giulia.ferrari@utenti.example";
        String doppio = Json.con(Map.of("nome", "Mario", "cognome", "Verdi", "dataNascita", "1990-04-12", "codiceFiscale", cf, "email", email),
                "nome", "Mario");
        assertErrore("EP-08", operatore.post("/api/v1/utenti", doppio), 409, "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore("EP-09", operatore.put("/api/v1/utenti/" + utente("Fontana"), doppio), 409, "CODICE_FISCALE_GIA_REGISTRATO");
    }
}
