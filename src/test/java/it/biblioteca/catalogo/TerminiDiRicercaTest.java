package it.biblioteca.catalogo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import it.biblioteca.catalogo.service.TerminiDiRicerca;

/** API-18 e 2.2 §2.2.8: termini troppo corti o nella lista di InnoDB scartati; operatori booleani neutralizzati. */
class TerminiDiRicercaTest {

    private static final Set<String> STOPWORD = Set.of("the", "la", "de", "about");

    private static TerminiDiRicerca analizza(String testo) {
        return TerminiDiRicerca.analizza(testo, 3, STOPWORD);
    }

    @Test
    void iTerminiUtiliDiventanoPrefissiObbligatori() {
        TerminiDiRicerca t = analizza("promessi sposi");
        assertThat(t.utili()).containsExactly("promessi", "sposi");
        assertThat(t.espressioneBooleana()).isEqualTo("+promessi* +sposi*");
        assertThat(t.ignorati()).isEmpty();
        assertThat(t.nessunTermineUtile()).isFalse();
    }

    @Test
    @DisplayName("I termini di meno di tre caratteri e quelli della lista sono scartati e riportati")
    void terminiCortiEInListaScartatiERiportati() {
        TerminiDiRicerca t = analizza("La storia di Roma");
        assertThat(t.utili()).containsExactly("storia", "roma");
        assertThat(t.ignorati()).containsExactly("la", "di");
        assertThat(t.espressioneBooleana()).isEqualTo("+storia* +roma*");
    }

    @Test
    void seNonRestaNessunTermineUtileLaRicercaEVuota() {
        TerminiDiRicerca t = analizza("la di");
        assertThat(t.nessunTermineUtile()).isTrue();
        assertThat(t.ignorati()).containsExactly("la", "di");
        assertThat(t.espressioneBooleana()).isEmpty();
    }

    @Test
    void tre_caratteriSonoAmmessi_dueNo() {
        assertThat(analizza("sei").utili()).containsExactly("sei");
        assertThat(analizza("io").ignorati()).containsExactly("io");
    }

    @Test
    void gliOperatoriBooleaniNonHannoEffetto() {
        TerminiDiRicerca t = analizza("+rosa -nome \"vento\" (mare) <luna> ~sole* @@x");
        assertThat(t.utili()).containsExactly("rosa", "nome", "vento", "mare", "luna", "sole");
        assertThat(t.espressioneBooleana()).doesNotContain("\"").doesNotContain("(").doesNotContain("<")
                .doesNotContain("~").doesNotContain("-").doesNotContain("@");
        assertThat(t.ignorati()).containsExactly("x");
    }

    @Test
    void ilTestoMalevoloNonDaErroriMaSoloTermini() {
        TerminiDiRicerca t = analizza("'; DROP TABLE titolo; --");
        assertThat(t.utili()).containsExactly("drop", "table", "titolo");
    }

    @Test
    void maiuscoleAccentiETrattiniSiNormalizzano() {
        assertThat(analizza("Èrba Levi-Montalcini").utili()).containsExactly("èrba", "levi", "montalcini");
        assertThat(analizza("promessi PROMESSI promessi").utili()).containsExactly("promessi");
    }

    @Test
    void testoVuotoONullNonDaTermini() {
        assertThat(analizza("   ").nessunTermineUtile()).isTrue();
        assertThat(TerminiDiRicerca.analizza(null, 3, STOPWORD).nessunTermineUtile()).isTrue();
    }
}
