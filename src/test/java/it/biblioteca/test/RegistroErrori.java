package it.biblioteca.test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Registro delle asserzioni sugli errori (V-19): ogni volta che un test verifica con successo stato e codice di una
 * risposta di errore ({@link Risposte#assertErrore}), qui resta una riga «metodo, percorso, stato, codice». A fine
 * esecuzione la JVM scrive {@code target/copertura-errori.csv}; lo script {@code scripts/controlla-copertura-errori.java}
 * lo confronta con gli elenchi di errori di 2.4 §2.4.4 e dice quali coppie endpoint-codice nessun test ha provato.
 * Non conosce gli endpoint: li risolve lo script.
 */
public final class RegistroErrori {

    private static final Set<String> RIGHE = ConcurrentHashMap.newKeySet();
    private static final Path FILE = Path.of(System.getProperty("copertura.errori", "target/copertura-errori.csv"));

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(RegistroErrori::scrivi, "registro-errori"));
    }

    private RegistroErrori() {
    }

    public static void registra(MvcResult risultato, int stato, String codice) {
        MockHttpServletRequest richiesta = risultato.getRequest();
        RIGHE.add(richiesta.getMethod() + "," + richiesta.getRequestURI() + "," + stato + "," + codice);
    }

    private static void scrivi() {
        try {
            Files.createDirectories(FILE.toAbsolutePath().getParent());
            List<String> righe = new ArrayList<>();
            righe.add("metodo,percorso,stato,codice");
            righe.addAll(new TreeSet<>(RIGHE));
            Files.write(FILE, righe, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
