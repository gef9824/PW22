package it.biblioteca.tesseramento;

import static it.biblioteca.test.Risposte.assertErrore;
import static it.biblioteca.test.Risposte.assertRichiestaNonValida;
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

import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.Json;
import it.biblioteca.test.ScriptSql;

/**
 * EP-14…EP-19 via HTTP (V-19): account del personale. I dati dimostrativi hanno un solo amministratore (Anna Moretti):
 * è il caso di {@code ULTIMO_AMMINISTRATORE}. Per questi endpoint un iscritto senza ruoli di servizio è come se non
 * esistesse (404).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class PersonaleHttpTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ServizioToken servizioToken;

    private ClienteHttp admin;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        admin = AccessiDiProva.come(mvc, jdbc, servizioToken, "Moretti");
    }

    private int utente(String cognome) {
        return jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
    }

    private List<String> ruoliInDb(int id) {
        return jdbc.queryForList("SELECT r.nome FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id WHERE ur.utente_id = ? "
                + "ORDER BY r.nome", String.class, id);
    }

    private boolean attivoInDb(int id) {
        return jdbc.queryForObject("SELECT attivo FROM utente WHERE id = ?", Boolean.class, id);
    }

    /** I dati anagrafici di {@link UtentiHttpTest} con un campo sostituito, più i ruoli indicati (JSON grezzo, es. {@code ["OPERATORE"]}). */
    private static String corpoAccount(String campo, Object valore, String ruoliJson) {
        String base = UtentiHttpTest.corpoNuovo(false, campo, valore);
        return base.substring(0, base.length() - 1) + (ruoliJson == null ? "" : ",\"ruoli\":" + ruoliJson) + "}";
    }

    private static String corpoAccount() {
        return corpoAccount(null, null, "[\"OPERATORE\"]");
    }

    // ------------------------------------------------------------------ EP-14

    @Test
    void l_elencoDelPersonaleHaSoloGliAccountDiServizioConLaFormaDiAccountDto() throws Exception {
        MvcResult r = admin.get("/api/v1/personale");
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.totaleElementi")).as("1 amministratore, 5 bibliotecari, 2 operatori").isEqualTo("8");
        assertThat(campo(r, "$.pagina")).isEqualTo("0");
        assertThat(campo(r, "$.dimensione")).isEqualTo("20");
        assertThat(lista(r, "$.contenuto[*].cognome")).contains("Moretti", "Santoro", "Marino").doesNotContain("Ferrari", "Esposito");
        MvcResult santoro = admin.get("/api/v1/personale?q=Santoro");
        assertThat(campo(santoro, "$.totaleElementi")).isEqualTo("1");
        assertThat(campo(santoro, "$.contenuto[0].id")).isEqualTo(String.valueOf(utente("Santoro")));
        assertThat(campo(santoro, "$.contenuto[0].nome")).isEqualTo("Bruno");
        assertThat(campo(santoro, "$.contenuto[0].codiceFiscale")).isEqualTo("DEMOBIB000000001");
        assertThat(campo(santoro, "$.contenuto[0].email")).isEqualTo("bruno.santoro@biblioteca.example");
        assertThat(lista(santoro, "$.contenuto[0].ruoli")).containsExactly("BIBLIOTECARIO");
        assertThat(campo(santoro, "$.contenuto[0].attivo")).isEqualTo("true");
        assertThat(campo(santoro, "$.contenuto[0].cambioPasswordRichiesto")).isEqualTo("false");
        assertThat(campo(santoro, "$.contenuto[0].tessera.situazione")).isEqualTo("ASSENTE");
        assertThat(corpo(santoro)).doesNotContain("passwordHash");
        assertThat(lista(admin.get("/api/v1/personale?q=DEMOOPE000000002"), "$.contenuto[*].cognome")).containsExactly("Rinaldi");
        assertThat(lista(admin.get("/api/v1/personale?q=gloria.marino@biblioteca.example"), "$.contenuto[*].cognome"))
                .containsExactly("Marino");
        assertThat(campo(admin.get("/api/v1/personale?dimensione=3&pagina=2"), "$.totalePagine")).isEqualTo("3");
        assertThat(lista(admin.get("/api/v1/personale?q=Ferrari"), "$.contenuto")).as("un iscritto non e' personale").isEmpty();
    }

    @Test
    void l_elencoDelPersonaleConParametriNonValidiDa400ConIlNomeDelParametro() throws Exception {
        assertRichiestaNonValida("q di un carattere", admin.get("/api/v1/personale?q=a"), "q");
        assertRichiestaNonValida("q di 255 caratteri", admin.get("/api/v1/personale?q=" + "a".repeat(255)), "q");
        assertRichiestaNonValida("pagina negativa", admin.get("/api/v1/personale?pagina=-1"), "pagina");
        assertRichiestaNonValida("pagina non numerica", admin.get("/api/v1/personale?pagina=x"), "pagina");
        assertRichiestaNonValida("dimensione zero", admin.get("/api/v1/personale?dimensione=0"), "dimensione");
        assertRichiestaNonValida("dimensione 101", admin.get("/api/v1/personale?dimensione=101"), "dimensione");
        assertRichiestaNonValida("dimensione non numerica", admin.get("/api/v1/personale?dimensione=x"), "dimensione");
    }

    // ------------------------------------------------------------------ EP-15

    @Test
    void laSchedaDiUnAccountDelPersonaleEUnIscrittoNonTrovato() throws Exception {
        MvcResult r = admin.get("/api/v1/personale/" + utente("Marino"));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(campo(r, "$.nome")).isEqualTo("Gloria");
        assertThat(lista(r, "$.ruoli")).containsExactly("OPERATORE");
        assertThat(campo(r, "$.attivo")).isEqualTo("true");

        assertErrore(admin.get("/api/v1/personale/99999"), 404, "UTENTE_NON_TROVATO");
        assertErrore("un iscritto non e' personale", admin.get("/api/v1/personale/" + utente("Ferrari")), 404, "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", admin.get("/api/v1/personale/abc"), "id");
    }

    // ------------------------------------------------------------------ EP-16

    @Test
    void laCreazioneDiUnAccountDaPasswordProvvisoriaESenzaTessera() throws Exception {
        MvcResult r = admin.post("/api/v1/personale", corpoAccount());
        assertThat(stato(r)).as(corpo(r)).isEqualTo(201);
        int id = Integer.parseInt(campo(r, "$.account.id"));
        assertThat(r.getResponse().getHeader("Location")).isEqualTo("/api/v1/personale/" + id);
        assertThat(campo(r, "$.account.nome")).isEqualTo("Mario");
        assertThat(lista(r, "$.account.ruoli")).containsExactly("OPERATORE");
        assertThat(campo(r, "$.account.attivo")).isEqualTo("true");
        assertThat(campo(r, "$.account.cambioPasswordRichiesto")).isEqualTo("true");
        assertThat(campo(r, "$.account.tessera.situazione")).as("la tessera la attiva l'operatore").isEqualTo("ASSENTE");
        assertThat(campo(r, "$.passwordProvvisoria")).hasSizeGreaterThanOrEqualTo(8);
        assertThat(ruoliInDb(id)).containsExactly("OPERATORE");

        MvcResult conUtente = admin.post("/api/v1/personale", corpoAccount("codiceFiscale", "BNCLRA80B41H501Y", "[\"BIBLIOTECARIO\",\"UTENTE\"]")
                .replace("mario.verdi@example.it", "laura.bianchi@example.it"));
        assertThat(stato(conUtente)).as(corpo(conUtente)).isEqualTo(201);
        assertThat(lista(conUtente, "$.account.ruoli")).containsExactlyInAnyOrder("BIBLIOTECARIO", "UTENTE");
    }

    @Test
    void laCreazioneConDatiNonValidiDa400ConINomiDeiCampi() throws Exception {
        for (Object[] caso : UtentiHttpTest.anagraficaNonValida()) {
            assertRichiestaNonValida((String) caso[0], admin.post("/api/v1/personale",
                    corpoAccount((String) caso[1], caso[2], "[\"OPERATORE\"]")), (String) caso[3]);
        }
        assertRichiestaNonValida("ruoli assenti", admin.post("/api/v1/personale", corpoAccount(null, null, null)), "ruoli");
        assertRichiestaNonValida("ruoli vuoti", admin.post("/api/v1/personale", corpoAccount(null, null, "[]")), "ruoli");
        assertRichiestaNonValida("ruoli duplicati", admin.post("/api/v1/personale", corpoAccount(null, null, "[\"OPERATORE\",\"OPERATORE\"]")),
                "ruoli");
        assertRichiestaNonValida("solo il ruolo UTENTE", admin.post("/api/v1/personale", corpoAccount(null, null, "[\"UTENTE\"]")), "ruoli");
        assertRichiestaNonValida("ruoli null", admin.post("/api/v1/personale", corpoAccount(null, null, "null")), "ruoli");
        assertRichiestaNonValida("ruolo sconosciuto", admin.post("/api/v1/personale", corpoAccount(null, null, "[\"DIRETTORE\"]")));
        assertRichiestaNonValida("ruoli di tipo testo", admin.post("/api/v1/personale", corpoAccount(null, null, "\"OPERATORE\"")));
        assertRichiestaNonValida("corpo vuoto", admin.post("/api/v1/personale", "{}"), "nome", "cognome", "dataNascita",
                "codiceFiscale", "email", "ruoli");
        assertRichiestaNonValida("nessun corpo", admin.post("/api/v1/personale", ""));
        for (Object[] caso : UtentiHttpTest.corpiIllegibili()) {
            assertRichiestaNonValida((String) caso[0], admin.post("/api/v1/personale", (String) caso[1]));
        }
        assertThat(campo(admin.get("/api/v1/personale"), "$.totaleElementi")).as("nessun account creato dai rifiuti").isEqualTo("8");
    }

    @Test
    @DisplayName("La creazione rifiuta codice fiscale ed email già registrati, anche di un iscritto")
    void creazioneRifiutaCodiceFiscaleEEmailGiaRegistrati() throws Exception {
        assertErrore(admin.post("/api/v1/personale", corpoAccount("codiceFiscale", "DEMOBIB000000001", "[\"OPERATORE\"]")), 409,
                "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore("codice fiscale di un iscritto", admin.post("/api/v1/personale",
                corpoAccount("codiceFiscale", "DEMOUTE000000001", "[\"OPERATORE\"]")), 409, "CODICE_FISCALE_GIA_REGISTRATO");
        assertErrore(admin.post("/api/v1/personale", corpoAccount("email", "Bruno.Santoro@biblioteca.example", "[\"OPERATORE\"]")), 409,
                "EMAIL_GIA_REGISTRATA");
        assertErrore("email di un iscritto", admin.post("/api/v1/personale",
                corpoAccount("email", "giulia.ferrari@utenti.example", "[\"OPERATORE\"]")), 409, "EMAIL_GIA_REGISTRATA");
        // un corpo non valido vince sul conflitto (API-07)
        assertRichiestaNonValida(admin.post("/api/v1/personale", corpoAccount("email", "non-una-email", "[\"OPERATORE\"]")), "email");
    }

    // ------------------------------------------------------------------ EP-17

    @Test
    void l_assegnazioneDeiRuoliSostituisceL_insieme() throws Exception {
        int santoro = utente("Santoro");
        MvcResult r = admin.put("/api/v1/personale/" + santoro + "/ruoli", Json.oggetto("ruoli", List.of("OPERATORE")));
        assertThat(stato(r)).as(corpo(r)).isEqualTo(200);
        assertThat(lista(r, "$.ruoli")).containsExactly("OPERATORE");
        assertThat(ruoliInDb(santoro)).containsExactly("OPERATORE");
        MvcResult conUtente = admin.put("/api/v1/personale/" + santoro + "/ruoli", Json.oggetto("ruoli", List.of("BIBLIOTECARIO", "UTENTE")));
        assertThat(lista(conUtente, "$.ruoli")).containsExactlyInAnyOrder("BIBLIOTECARIO", "UTENTE");
        assertThat(ruoliInDb(santoro)).containsExactly("BIBLIOTECARIO", "UTENTE");
        // l'amministratore può tenere il proprio ruolo cambiando gli altri
        MvcResult stesso = admin.put("/api/v1/personale/" + utente("Moretti") + "/ruoli", Json.oggetto("ruoli", List.of("AMMINISTRATORE", "OPERATORE")));
        assertThat(stato(stesso)).as(corpo(stesso)).isEqualTo(200);
    }

    @Test
    void l_assegnazioneDeiRuoliControllaIlCorpoLaRisorsaEL_ultimoAmministratore() throws Exception {
        int santoro = utente("Santoro");
        String url = "/api/v1/personale/" + santoro + "/ruoli";
        assertRichiestaNonValida("ruoli assenti", admin.put(url, "{}"), "ruoli");
        assertRichiestaNonValida("ruoli vuoti", admin.put(url, Json.oggetto("ruoli", List.of())), "ruoli");
        assertRichiestaNonValida("ruoli duplicati", admin.put(url, Json.oggetto("ruoli", List.of("OPERATORE", "OPERATORE"))), "ruoli");
        assertRichiestaNonValida("solo UTENTE", admin.put(url, Json.oggetto("ruoli", List.of("UTENTE"))), "ruoli");
        assertRichiestaNonValida("ruolo sconosciuto", admin.put(url, Json.oggetto("ruoli", List.of("DIRETTORE"))));
        assertRichiestaNonValida("JSON malformato", admin.put(url, "{"));
        assertRichiestaNonValida("id non numerico", admin.put("/api/v1/personale/abc/ruoli", Json.oggetto("ruoli", List.of("OPERATORE"))), "id");
        assertThat(ruoliInDb(santoro)).as("i rifiuti non cambiano i ruoli").containsExactly("BIBLIOTECARIO");

        assertErrore(admin.put("/api/v1/personale/99999/ruoli", Json.oggetto("ruoli", List.of("OPERATORE"))), 404, "UTENTE_NON_TROVATO");
        assertErrore("un iscritto non e' personale", admin.put("/api/v1/personale/" + utente("Ferrari") + "/ruoli",
                Json.oggetto("ruoli", List.of("OPERATORE"))), 404, "UTENTE_NON_TROVATO");
        // API-07: il 400 vince sul 404
        assertRichiestaNonValida(admin.put("/api/v1/personale/99999/ruoli", "{}"), "ruoli");

        int moretti = utente("Moretti");
        assertErrore("togliere il ruolo all'ultimo amministratore", admin.put("/api/v1/personale/" + moretti + "/ruoli",
                Json.oggetto("ruoli", List.of("BIBLIOTECARIO"))), 409, "ULTIMO_AMMINISTRATORE");
        assertThat(ruoliInDb(moretti)).containsExactly("AMMINISTRATORE");
        // con un secondo amministratore si può; poi il secondo è l'ultimo
        assertThat(stato(admin.put(url, Json.oggetto("ruoli", List.of("AMMINISTRATORE"))))).isEqualTo(200);
        assertThat(stato(admin.put("/api/v1/personale/" + moretti + "/ruoli", Json.oggetto("ruoli", List.of("BIBLIOTECARIO"))))).isEqualTo(200);
        assertErrore(admin.put(url, Json.oggetto("ruoli", List.of("OPERATORE"))), 409, "ULTIMO_AMMINISTRATORE");
    }

    // ------------------------------------------------------------------ EP-18, EP-19

    @Test
    void laDisattivazioneEL_riattivazioneCambianoLoStatoESonoIdempotenti() throws Exception {
        int santoro = utente("Santoro");
        MvcResult off = admin.post("/api/v1/personale/" + santoro + "/disattivazione");
        assertThat(stato(off)).as(corpo(off)).isEqualTo(200);
        assertThat(campo(off, "$.attivo")).isEqualTo("false");
        assertThat(campo(off, "$.id")).isEqualTo(String.valueOf(santoro));
        assertThat(attivoInDb(santoro)).isFalse();
        assertThat(campo(admin.post("/api/v1/personale/" + santoro + "/disattivazione"), "$.attivo")).as("idempotente").isEqualTo("false");

        MvcResult on = admin.post("/api/v1/personale/" + santoro + "/riattivazione");
        assertThat(stato(on)).as(corpo(on)).isEqualTo(200);
        assertThat(campo(on, "$.attivo")).isEqualTo("true");
        assertThat(attivoInDb(santoro)).isTrue();
        assertThat(campo(admin.post("/api/v1/personale/" + santoro + "/riattivazione"), "$.attivo")).as("idempotente").isEqualTo("true");
    }

    @Test
    void laDisattivazioneRifiutaL_ultimoAmministratoreEGliAccountCheNonSonoPersonale() throws Exception {
        int moretti = utente("Moretti");
        assertErrore(admin.post("/api/v1/personale/" + moretti + "/disattivazione"), 409, "ULTIMO_AMMINISTRATORE");
        assertThat(attivoInDb(moretti)).isTrue();
        assertErrore(admin.post("/api/v1/personale/99999/disattivazione"), 404, "UTENTE_NON_TROVATO");
        assertErrore("un iscritto non e' personale", admin.post("/api/v1/personale/" + utente("Ferrari") + "/disattivazione"), 404,
                "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", admin.post("/api/v1/personale/abc/disattivazione"), "id");

        // con un secondo amministratore Anna può disattivarsi; Bruno resta l'ultimo e non può
        int santoro = utente("Santoro");
        assertThat(stato(admin.put("/api/v1/personale/" + santoro + "/ruoli", Json.oggetto("ruoli", List.of("AMMINISTRATORE"))))).isEqualTo(200);
        assertThat(stato(admin.post("/api/v1/personale/" + moretti + "/disattivazione"))).isEqualTo(200);
        assertErrore(admin.post("/api/v1/personale/" + santoro + "/disattivazione"), 409, "ULTIMO_AMMINISTRATORE");
    }

    @Test
    void laRiattivazioneRifiutaLAccountInesistenteOChePersonaleNon() throws Exception {
        assertErrore(admin.post("/api/v1/personale/99999/riattivazione"), 404, "UTENTE_NON_TROVATO");
        assertErrore("un iscritto non e' personale", admin.post("/api/v1/personale/" + utente("Ferrari") + "/riattivazione"), 404,
                "UTENTE_NON_TROVATO");
        assertRichiestaNonValida("id non numerico", admin.post("/api/v1/personale/abc/riattivazione"), "id");
    }

    // ------------------------------------------------------------------ ordine dei controlli del servizio (API-07)

    @Test
    void conIlCodiceFiscaleEL_emailGiaRegistratiSiSegnalaSempreIlCodiceFiscale() throws Exception {
        String doppio = Json.con(java.util.Map.of("nome", "Mario", "cognome", "Verdi", "dataNascita", "1990-04-12",
                "codiceFiscale", "DEMOBIB000000001", "email", "bruno.santoro@biblioteca.example", "ruoli", List.of("OPERATORE")), "nome", "Mario");
        assertErrore("EP-16", admin.post("/api/v1/personale", doppio), 409, "CODICE_FISCALE_GIA_REGISTRATO");
    }
}
