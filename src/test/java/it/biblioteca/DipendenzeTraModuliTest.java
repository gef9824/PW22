package it.biblioteca;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Le regole di dipendenza di 2.1 §2.1.5: nessun ciclo, {@code comune} non dipende da nessuno, {@code tesseramento}
 * solo da {@code comune}, {@code sicurezza} da {@code tesseramento}, {@code prestiti} da {@code tesseramento} e
 * {@code catalogo}, {@code prenotazioni} da {@code tesseramento}; {@code prestiti} e {@code prenotazioni} non si
 * conoscono; {@code reportistica} legge tutti in sola lettura (con le sole classi di {@code comune}: il resto e' SQL).
 * Si controllano le istruzioni {@code import} del codice di produzione.
 */
class DipendenzeTraModuliTest {

    private static final Map<String, Set<String>> AMMESSE = Map.of(
            "comune", Set.of(),
            "tesseramento", Set.of("comune"),
            "sicurezza", Set.of("comune", "tesseramento"),
            "catalogo", Set.of("comune"),
            "prestiti", Set.of("comune", "tesseramento", "catalogo"),
            "prenotazioni", Set.of("comune", "tesseramento"),
            "reportistica", Set.of("comune"));

    private static final Pattern IMPORT = Pattern.compile("^import (?:static )?it\\.biblioteca\\.(\\w+)\\.", Pattern.MULTILINE);

    @Test
    void ogniModuloImportaSoloDaiModuliAmmessi() throws IOException {
        Path radice = Path.of("src/main/java/it/biblioteca");
        List<String> violazioni = new ArrayList<>();
        for (String modulo : AMMESSE.keySet()) {
            Path cartella = radice.resolve(modulo);
            if (!Files.isDirectory(cartella)) {
                continue; // modulo non ancora realizzato
            }
            try (Stream<Path> file = Files.walk(cartella)) {
                for (Path sorgente : file.filter(p -> p.toString().endsWith(".java")).toList()) {
                    Matcher m = IMPORT.matcher(Files.readString(sorgente, StandardCharsets.UTF_8));
                    while (m.find()) {
                        String altro = m.group(1);
                        if (!altro.equals(modulo) && !AMMESSE.get(modulo).contains(altro)) {
                            violazioni.add(sorgente.getFileName() + " (" + modulo + ") importa da " + altro);
                        }
                    }
                }
            }
        }
        assertThat(violazioni).as("dipendenze non ammesse da 2.1 §2.1.5").isEmpty();
    }
}
