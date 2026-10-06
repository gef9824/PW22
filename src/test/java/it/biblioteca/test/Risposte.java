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
        assertThat(stato(r)).as(corpo(r)).isEqualTo(stato);
        assertThat(campo(r, "$.codice")).isEqualTo(codice);
        assertThat(campo(r, "$.messaggio")).isNotBlank();
        assertThat(campo(r, "$.istante")).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}");
    }
}
