package it.biblioteca.test;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.springframework.test.web.servlet.MvcResult;

import com.jayway.jsonpath.JsonPath;

/** Letture comode delle risposte JSON nei test HTTP. */
public final class Risposte {

    private Risposte() {
    }

    public static int stato(MvcResult r) {
        return r.getResponse().getStatus();
    }

    public static String corpo(MvcResult r) throws Exception {
        return r.getResponse().getContentAsString();
    }

    /** Valore del percorso JSON come testo (i numeri e i booleani senza virgolette). */
    public static String campo(MvcResult r, String percorso) throws Exception {
        return String.valueOf((Object) JsonPath.read(corpo(r), percorso));
    }

    public static <T> List<T> lista(MvcResult r, String percorso) throws Exception {
        return JsonPath.read(corpo(r), percorso);
    }

    /** Verifica un errore del formato unico di API-05 con stato e codice attesi. */
    public static void assertErrore(MvcResult r, int stato, String codice) throws Exception {
        verificaErrore(r, stato, codice);
        RegistroErrori.registra(r, stato, codice);
    }

    /**
     * Come {@link #assertErrore(MvcResult, int, String)} ma senza lasciare traccia nel {@link RegistroErrori}: per i
     * controlli trasversali (CSRF, password provvisoria), che non provano il codice proprio di un endpoint.
     */
    public static void verificaErrore(MvcResult r, int stato, String codice) throws Exception {
        assertThat(stato(r)).as(corpo(r)).isEqualTo(stato);
        assertThat(campo(r, "$.codice")).isEqualTo(codice);
        assertThat(campo(r, "$.messaggio")).isNotBlank();
        assertThat(campo(r, "$.istante")).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");
    }

    /** Come {@link #assertErrore(MvcResult, int, String)}, con il nome del caso nel messaggio quando il test e' una tabella di casi. */
    public static void assertErrore(String caso, MvcResult r, int stato, String codice) throws Exception {
        try {
            assertErrore(r, stato, codice);
        } catch (AssertionError e) {
            throw new AssertionError(caso + ": " + e.getMessage(), e);
        }
    }

    public static void assertRichiestaNonValida(String caso, MvcResult r, String... campi) throws Exception {
        try {
            assertRichiestaNonValida(r, campi);
        } catch (AssertionError e) {
            throw new AssertionError(caso + ": " + e.getMessage(), e);
        }
    }

    /** Come {@link #assertErrore} per un 400 {@code RICHIESTA_NON_VALIDA}, e verifica che l'elenco {@code campi} contenga i nomi indicati. */
    public static void assertRichiestaNonValida(MvcResult r, String... campi) throws Exception {
        assertErrore(r, 400, "RICHIESTA_NON_VALIDA");
        if (campi.length > 0) {
            assertThat(lista(r, "$.campi[*].campo")).as(corpo(r)).contains((Object[]) campi);
        }
    }
}
