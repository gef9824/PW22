package it.biblioteca.sicurezza;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Matrice di autorizzazione di 2.4 §2.4.6 per gli endpoint implementati (EP-01…EP-57): ogni endpoint per ciascuno dei
 * cinque attori, con l'esito atteso <b>Sì</b> (la chiamata supera i controlli di accesso e arriva alla validazione o al
 * servizio, qualunque ne sia l'esito), <b>401</b> ({@code NON_AUTENTICATO}) o <b>403</b> ({@code ACCESSO_NEGATO}).
 * I casi sono generati dalla tabella sotto, che e' la copia della matrice. Gli endpoint dei moduli successivi
 * aggiungeranno le loro righe.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class MatriceAccessoTest {

    enum Attore { VISITATORE, UTENTE, OPERATORE, BIBLIOTECARIO, AMMINISTRATORE }

    /** Un endpoint: metodo, percorso (con id inesistente), corpo e gli esiti per i cinque attori, nell'ordine di Attore. */
    record Riga(String id, String metodo, String percorso, String corpo, String... esiti) {
    }

    private static final String S = "Sì";

    static final List<Riga> MATRICE = List.of(
            new Riga("EP-01", "POST", "/autenticazione/accesso", "{\"email\":\"nessuno@x.example\",\"password\":\"password-sbagliata\"}", S, S, S, S, S),
            new Riga("EP-02", "POST", "/autenticazione/uscita", null, "401", S, S, S, S),
            new Riga("EP-03", "PUT", "/autenticazione/password", "{}", "401", S, S, S, S),
            new Riga("EP-04", "GET", "/autenticazione/sessione", null, "401", S, S, S, S),
            new Riga("EP-05", "POST", "/preiscrizioni", "{}", S, "403", "403", "403", "403"),
            new Riga("EP-06", "GET", "/utenti?q=Rossi", null, "401", "403", S, S, "403"),
            new Riga("EP-07", "GET", "/utenti/9999", null, "401", "403", S, S, "403"),
            new Riga("EP-08", "POST", "/utenti", "{}", "401", "403", S, S, "403"),
            new Riga("EP-09", "PUT", "/utenti/9999", "{}", "401", "403", S, S, "403"),
            new Riga("EP-10", "POST", "/utenti/9999/tessera/attivazione", null, "401", "403", S, S, "403"),
            new Riga("EP-11", "POST", "/utenti/9999/tessera/rinnovo", null, "401", "403", S, S, "403"),
            new Riga("EP-12", "GET", "/me/profilo", null, "401", S, "403", "403", "403"),
            new Riga("EP-13", "PUT", "/me/profilo", "{}", "401", S, "403", "403", "403"),
            new Riga("EP-14", "GET", "/personale", null, "401", "403", "403", "403", S),
            new Riga("EP-15", "GET", "/personale/9999", null, "401", "403", "403", "403", S),
            new Riga("EP-16", "POST", "/personale", "{}", "401", "403", "403", "403", S),
            new Riga("EP-17", "PUT", "/personale/9999/ruoli", "{}", "401", "403", "403", "403", S),
            new Riga("EP-18", "POST", "/personale/9999/disattivazione", null, "401", "403", "403", "403", S),
            new Riga("EP-19", "POST", "/personale/9999/riattivazione", null, "401", "403", "403", "403", S),
            new Riga("EP-20", "GET", "/titoli?q=promessi", null, S, S, S, S, S),
            new Riga("EP-21", "GET", "/titoli/9999", null, S, S, S, S, S),
            new Riga("EP-22", "GET", "/generi", null, S, S, S, S, S),
            new Riga("EP-23", "GET", "/autori?q=Le", null, "401", "403", "403", S, "403"),
            new Riga("EP-24", "POST", "/autori", "{}", "401", "403", "403", S, "403"),
            new Riga("EP-25", "POST", "/generi", "{}", "401", "403", "403", S, "403"),
            new Riga("EP-26", "POST", "/titoli", "{}", "401", "403", "403", S, "403"),
            new Riga("EP-27", "PUT", "/titoli/9999", "{}", "401", "403", "403", S, "403"),
            new Riga("EP-28", "GET", "/titoli/9999/copie", null, "401", "403", "403", S, "403"),
            new Riga("EP-29", "POST", "/titoli/9999/copie", "{}", "401", "403", "403", S, "403"),
            new Riga("EP-30", "POST", "/copie/9999/ritiro", null, "401", "403", "403", S, "403"),
            new Riga("EP-31", "GET", "/copie?codiceInventario=NON-ESISTE", null, "401", "403", S, S, "403"),
            new Riga("EP-32", "POST", "/prestiti", "{}", "401", "403", S, S, "403"),
            new Riga("EP-33", "GET", "/prestiti/aperti?codiceInventario=NON-ESISTE", null, "401", "403", S, S, "403"),
            new Riga("EP-34", "POST", "/prestiti/restituzioni", "{}", "401", "403", S, S, "403"),
            new Riga("EP-35", "GET", "/prestiti", null, "401", "403", S, S, "403"),
            new Riga("EP-36", "GET", "/me/prestiti", null, "401", S, "403", "403", "403"),
            new Riga("EP-37", "GET", "/spazi", null, S, S, S, S, S),
            new Riga("EP-38", "GET", "/disponibilita/fasce?spazioId=9999&data=2030-01-07", null, S, S, S, S, S),
            new Riga("EP-39", "GET", "/disponibilita/risorse?spazioId=9999&inizioFascia=2030-01-07T10:00:00", null, S, S, S, S, S),
            new Riga("EP-40", "POST", "/prenotazioni", "{}", "401", S, "403", "403", "403"),
            new Riga("EP-41", "GET", "/me/prenotazioni", null, "401", S, "403", "403", "403"),
            new Riga("EP-42", "POST", "/prenotazioni/9999/annullamento", null, "401", S, "403", "403", "403"),
            new Riga("EP-43", "GET", "/prenotazioni?data=2030-01-07", null, "401", "403", S, S, "403"),
            new Riga("EP-44", "POST", "/prenotazioni/9999/check-in", null, "401", "403", S, S, "403"),
            new Riga("EP-45", "POST", "/spazi", "{}", "401", "403", "403", "403", S),
            new Riga("EP-46", "PUT", "/spazi/9999", "{}", "401", "403", "403", "403", S),
            new Riga("EP-47", "POST", "/spazi/9999/risorse", "{}", "401", "403", "403", "403", S),
            new Riga("EP-48", "PUT", "/risorse/9999", "{}", "401", "403", "403", "403", S),
            new Riga("EP-49", "POST", "/risorse/9999/disattivazione", null, "401", "403", "403", "403", S),
            new Riga("EP-50", "POST", "/risorse/9999/attivazione", null, "401", "403", "403", "403", S),
            new Riga("EP-51", "GET", "/report/utenti-attivi", null, "401", "403", "403", "403", S),
            new Riga("EP-52", "GET", "/report/prestiti-per-mese", null, "401", "403", "403", "403", S),
            new Riga("EP-53", "GET", "/report/prestiti-in-ritardo", null, "401", "403", "403", "403", S),
            new Riga("EP-54", "GET", "/report/occupazione", null, "401", "403", "403", "403", S),
            new Riga("EP-55", "GET", "/report/mancata-presentazione", null, "401", "403", "403", "403", S),
            new Riga("EP-56", "GET", "/report/titoli-piu-prestati", null, "401", "403", "403", "403", S),
            new Riga("EP-57", "GET", "/report/nuove-iscrizioni", null, "401", "403", "403", "403", S));

    private static final Map<Attore, String> ACCOUNT = new EnumMap<>(Map.of(
            Attore.UTENTE, "giulia.ferrari@utenti.example",
            Attore.OPERATORE, "gloria.marino@biblioteca.example",
            Attore.BIBLIOTECARIO, "bruno.santoro@biblioteca.example",
            Attore.AMMINISTRATORE, "anna.moretti@biblioteca.example"));

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
    }

    @TestFactory
    Stream<DynamicTest> matriceDiAutorizzazione() throws Exception {
        // un accesso per ruolo; ogni cella parte da una copia dei cookie (cosi' "uscita" non toglie l'accesso agli altri)
        Map<Attore, ClienteHttp> sessioni = new EnumMap<>(Attore.class);
        ClienteHttp visitatore = new ClienteHttp(mvc).visitaPaginaPubblica();
        sessioni.put(Attore.VISITATORE, visitatore);
        for (var e : ACCOUNT.entrySet()) {
            ClienteHttp b = new ClienteHttp(mvc);
            assertThat(b.accedi(e.getValue(), "PasswordDemo1").getResponse().getStatus()).isEqualTo(200);
            sessioni.put(e.getKey(), b);
        }

        List<DynamicTest> casi = new ArrayList<>();
        for (Riga riga : MATRICE) {
            for (Attore attore : Attore.values()) {
                String atteso = riga.esiti()[attore.ordinal()];
                String nome = riga.id() + " " + riga.metodo() + " " + riga.percorso() + " · " + attore + " → " + atteso;
                casi.add(DynamicTest.dynamicTest(nome, () -> verifica(riga, attore, atteso, sessioni.get(attore))));
            }
        }
        return casi.stream();
    }

    private void verifica(Riga riga, Attore attore, String atteso, ClienteHttp sessione) throws Exception {
        ClienteHttp cliente = new ClienteHttp(mvc);
        for (String cookie : List.of(ClienteHttp.COOKIE_XSRF, ClienteHttp.COOKIE_TOKEN)) {
            if (sessione.cookie(cookie) != null) {
                cliente.impostaCookie(cookie, sessione.cookie(cookie));
            }
        }
        String url = "/api/v1" + riga.percorso();
        MvcResult r = switch (riga.metodo()) {
            case "GET" -> cliente.get(url);
            case "POST" -> riga.corpo() == null ? cliente.post(url) : cliente.post(url, riga.corpo());
            case "PUT" -> cliente.put(url, riga.corpo());
            default -> throw new IllegalStateException(riga.metodo());
        };
        int stato = r.getResponse().getStatus();
        String corpo = r.getResponse().getContentAsString();
        String codice = corpo.startsWith("{") && corpo.contains("\"codice\"") ? JsonPath.read(corpo, "$.codice") : "";

        switch (atteso) {
            case "401" -> {
                assertThat(stato).as("%s %s: %s", riga.id(), attore, corpo).isEqualTo(401);
                assertThat(codice).isEqualTo("NON_AUTENTICATO");
            }
            case "403" -> {
                assertThat(stato).as("%s %s: %s", riga.id(), attore, corpo).isEqualTo(403);
                assertThat(codice).isEqualTo("ACCESSO_NEGATO");
            }
            default -> {
                // "Si'": nessun codice dei controlli di accesso (una risposta 401 CREDENZIALI_ERRATE o 409 e' un esito del servizio)
                assertThat(codice).as("%s %s: %s", riga.id(), attore, corpo)
                        .isNotIn("NON_AUTENTICATO", "ACCESSO_NEGATO", "CAMBIO_PASSWORD_RICHIESTO");
            }
        }
    }

    /** La tabella di questo test deve essere uguale a quella di 2.4 §2.4.6 (la fonte): si legge dal documento. */
    @org.junit.jupiter.api.Test
    void laTabellaCoincideConLaMatriceDelDocumento2_4() throws Exception {
        java.nio.file.Path documento = java.nio.file.Path.of("docs/01-analisi/Fase_2/2.4_Progettazione_API.md");
        List<String> righe = java.nio.file.Files.readAllLines(documento, java.nio.charset.StandardCharsets.UTF_8);
        Map<String, List<String>> dalDocumento = new java.util.LinkedHashMap<>();
        for (String riga : righe) {
            String r = riga.strip();
            if (r.matches("\\| EP-\\d{2} \\| `[A-Z]+ [^`]+` \\|.*")) {
                String[] celle = r.split("\\|");
                if (celle.length != 8 || !celle[3].strip().matches("Sì|401|403")) {
                    continue; // non e' la tabella della matrice (altre tabelle del capitolo hanno le stesse sigle)
                }
                // celle[0] vuota, [1] ID, [2] endpoint, [3..7] i cinque attori
                dalDocumento.put(celle[1].strip(), List.of(celle[3].strip(), celle[4].strip(), celle[5].strip(),
                        celle[6].strip(), celle[7].strip()));
            }
        }
        for (Riga riga : MATRICE) {
            assertThat(dalDocumento).as("riga %s presente in 2.4", riga.id()).containsKey(riga.id());
            assertThat(List.of(riga.esiti())).as("esiti di %s", riga.id()).isEqualTo(dalDocumento.get(riga.id()));
        }
    }

    @org.junit.jupiter.api.Test
    void laTabellaCopreGliEndpointImplementatiPerCinqueAttori() {
        assertThat(MATRICE).hasSize(57);
        assertThat(MATRICE).allSatisfy(r -> assertThat(r.esiti()).hasSize(5));
        long negate = MATRICE.stream().flatMap(r -> Stream.of(r.esiti())).filter(e -> !e.equals(S)).count();
        // celle negate per EP-01…EP-57 secondo 2.4 §2.4.6: 57 × 5 = 285 celle, 178 negate (401 o 403)
        assertThat(negate).isEqualTo(178);
    }
}
