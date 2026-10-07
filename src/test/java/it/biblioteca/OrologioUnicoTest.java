package it.biblioteca;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * V-11: le regole di fascia, il job e ogni altra lettura dell'ora usano solo il {@code Clock} iniettato. Nel codice di
 * produzione non si chiede mai l'ora al sistema ({@code now()} senza orologio, {@code currentTimeMillis}, {@code Date}):
 * l'unica eccezione e' la definizione del fuso in {@code ConfigurazioneTempo}. Cosi' i test possono fissare l'istante.
 */
class OrologioUnicoTest {

    private static final Pattern ORA_DIRETTA = Pattern.compile(
            "\\.now\\(\\s*\\)|\\.now\\(\\s*(?!clock\\b)[A-Za-z_.]*(?:ZoneId|FUSO|ZoneOffset)[^)]*\\)|currentTimeMillis|nanoTime|new\\s+Date\\(|Calendar\\.getInstance");

    @Test
    void nelCodiceDiProduzioneLOraSiLeggeSoloDalClockIniettato() throws IOException {
        List<String> fuoriPosto = new ArrayList<>();
        try (Stream<Path> file = Files.walk(Path.of("src/main/java/it/biblioteca"))) {
            for (Path sorgente : file.filter(p -> p.toString().endsWith(".java")).toList()) {
                String testo = Files.readString(sorgente, StandardCharsets.UTF_8);
                if (ORA_DIRETTA.matcher(testo).find()) {
                    fuoriPosto.add(sorgente.getFileName().toString());
                }
            }
        }
        assertThat(fuoriPosto).as("sorgenti che leggono l'ora del sistema senza passare dal Clock").isEmpty();
    }

    @Test
    void ilModelloDellaFasciaNonConosceIlClock() throws IOException {
        String fascia = Files.readString(Path.of("src/main/java/it/biblioteca/prenotazioni/entity/Fascia.java"), StandardCharsets.UTF_8);
        String prenotazione = Files.readString(Path.of("src/main/java/it/biblioteca/prenotazioni/entity/Prenotazione.java"), StandardCharsets.UTF_8);
        assertThat(fascia).as("Fascia riceve sempre l'istante").doesNotContain("Clock");
        assertThat(prenotazione).as("Prenotazione riceve sempre l'istante").doesNotContain("Clock");
    }

    @Test
    void ilJobHaSoloIlServizioComeDipendenza() throws IOException {
        String job = Files.readString(Path.of("src/main/java/it/biblioteca/prenotazioni/service/ChiusuraPrenotazioniJob.java"),
                StandardCharsets.UTF_8);
        assertThat(job).as("il job non ha un'ora ne' regole proprie").doesNotContain("import java.time")
                .doesNotContain("Clock clock").doesNotContain("import it.biblioteca.prenotazioni.entity");
    }
}
