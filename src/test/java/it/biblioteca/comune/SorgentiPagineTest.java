package it.biblioteca.comune;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Regole delle pagine controllate sui sorgenti (2.5, G-08, V-23): nessun dato inserito come HTML nel JavaScript, nessun
 * indirizzo esterno, nessuna libreria oltre a Bootstrap servito in locale; nei template ogni campo ha l'etichetta, ogni
 * pagina ha un solo {@code h1} e il suo avviso con {@code role="alert"}, e nessun gestore di eventi scritto nell'HTML.
 */
class SorgentiPagineTest {

    private static final Path JS = Path.of("src/main/resources/static/js");
    private static final Path TEMPLATE = Path.of("src/main/resources/templates");
    private static final Pattern HTML_DA_DATI = Pattern.compile("innerHTML|outerHTML|insertAdjacentHTML|document\\.write|\\.html\\(|eval\\(|new Function\\(");
    private static final Pattern ESTERNO = Pattern.compile("https?://|//cdn\\.|\\bimport\\s+.*from\\s+['\"]");

    private static List<Path> file(Path radice, String estensione) throws IOException {
        try (Stream<Path> s = Files.walk(radice)) {
            return s.filter(p -> p.toString().endsWith(estensione)).toList();
        }
    }

    @Test
    void ilJavaScriptNonInserisceDatiComeHtmlNeCaricaCodiceEsterno() throws IOException {
        List<String> problemi = new ArrayList<>();
        for (Path p : file(JS, ".js")) {
            String testo = Files.readString(p, StandardCharsets.UTF_8);
            if (HTML_DA_DATI.matcher(testo).find()) {
                problemi.add(p.getFileName() + ": HTML costruito da dati");
            }
            String senzaCommenti = testo.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\\n]*", "");
            if (ESTERNO.matcher(senzaCommenti).find()) {
                problemi.add(p.getFileName() + ": riferimento esterno");
            }
            // nessun dato (password provvisorie comprese) nei log del browser, nello storage o nei cookie scritti dalla pagina
            if (Pattern.compile("console\\.|localStorage|sessionStorage|document\\.cookie\\s*=").matcher(senzaCommenti).find()) {
                problemi.add(p.getFileName() + ": scrive nella console, nello storage o nei cookie");
            }
        }
        assertThat(problemi).isEmpty();
    }

    @Test
    @DisplayName("I template hanno le etichette, un solo h1, gli avvisi e niente di inline né di esterno")
    void templateConEtichetteUnSoloH1ENienteInline() throws IOException {
        List<String> problemi = new ArrayList<>();
        Pattern campo = Pattern.compile("<(input|select|textarea)\\b([^>]*)>", Pattern.DOTALL);
        for (Path p : file(TEMPLATE, ".html")) {
            if (p.toString().replace('\\', '/').contains("/comune/") || p.toString().replace('\\', '/').contains("/error/")) {
                continue;
            }
            String testo = Files.readString(p, StandardCharsets.UTF_8);
            String nome = p.getFileName().toString();
            var m = campo.matcher(testo);
            while (m.find()) {
                String attributi = m.group(2);
                if (attributi.contains("type=\"hidden\"")) {
                    continue;
                }
                var id = Pattern.compile("\\bid=\"([^\"]+)\"").matcher(attributi);
                if (!id.find() || !testo.contains("for=\"" + id.group(1) + "\"")) {
                    problemi.add(nome + ": campo senza etichetta (" + attributi.strip().replaceAll("\\s+", " ") + ")");
                }
            }
            long h1 = Pattern.compile("<h1\\b").matcher(testo).results().count();
            if (h1 != 1) {
                problemi.add(nome + ": " + h1 + " elementi h1");
            }
            if (!testo.contains("id=\"banner\"") || !testo.contains("role=\"alert\"")) {
                problemi.add(nome + ": manca l'area degli avvisi");
            }
            if (Pattern.compile("\\son(click|change|submit|load)=").matcher(testo).find() || testo.contains("<script>") && testo.matches("(?s).*<script>[^<]+</script>.*")) {
                problemi.add(nome + ": codice JavaScript scritto nell'HTML");
            }
            if (ESTERNO.matcher(testo.replace("http://www.thymeleaf.org", "")).find()) {
                problemi.add(nome + ": riferimento esterno");
            }
        }
        assertThat(problemi).isEmpty();
    }
}
