import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controllo della copertura degli errori (V-19, passo 4.2). Legge da 2.4 §2.4.4 l'elenco «Errori» di ogni endpoint
 * (EP-01…EP-57) e da {@code target/copertura-errori.csv} le verifiche di stato e codice eseguite dalla suite
 * ({@code RegistroErrori}), e stampa le coppie endpoint-codice che nessun test ha provato. Esce con 1 se ne manca una.
 * Solo JDK. Si lancia dopo la suite completa:
 *
 *   .\mvnw.cmd test
 *   java scripts/controlla-copertura-errori.java [file.csv] [2.4_Progettazione_API.md]
 *
 * Con una suite parziale (una sola classe) il file e' parziale e il controllo fallisce: e' voluto.
 */
public class ControllaCoperturaErrori {

    record Endpoint(String id, String metodo, Pattern percorso, String testo) {
    }

    public static void main(String[] argomenti) throws IOException {
        Path csv = Path.of(argomenti.length > 0 ? argomenti[0] : "target/copertura-errori.csv");
        Path doc = Path.of(argomenti.length > 1 ? argomenti[1]
                : "docs/01-analisi/Fase_2/2.4_Progettazione_API.md");
        if (!Files.exists(csv)) {
            System.err.println("File non trovato: " + csv + " (eseguire prima la suite completa)");
            System.exit(2);
        }

        List<Endpoint> endpoint = new ArrayList<>();
        Map<String, Set<String>> attesi = new LinkedHashMap<>();
        String corrente = null;
        Pattern intestazione = Pattern.compile("^\\*\\*(EP-\\d+) · `([A-Z]+) ([^`]+)`");
        Pattern errore = Pattern.compile("(\\d{3}) `([A-Z_]+)`");
        for (String riga : Files.readAllLines(doc, StandardCharsets.UTF_8)) {
            Matcher m = intestazione.matcher(riga);
            if (m.find()) {
                corrente = m.group(1);
                String regex = m.group(3).replaceAll("\\{[a-z]+}", "[^/]+");
                endpoint.add(new Endpoint(corrente, m.group(2), Pattern.compile(regex), m.group(2) + " " + m.group(3)));
                attesi.put(corrente, new LinkedHashSet<>());
            } else if (corrente != null && riga.startsWith("- Errori")) {
                Matcher e = errore.matcher(riga);
                while (e.find()) {
                    attesi.get(corrente).add(e.group(1) + " " + e.group(2));
                }
            } else if (riga.startsWith("## 2.4.5")) {
                corrente = null;
            }
        }

        Map<String, Set<String>> provati = new LinkedHashMap<>();
        int righe = 0;
        int senzaEndpoint = 0;
        List<String> tutte = Files.readAllLines(csv, StandardCharsets.UTF_8);
        for (String riga : tutte.subList(1, tutte.size())) {
            String[] c = riga.split(",", 4);
            righe++;
            String percorso = c[1].startsWith("/api/v1") ? c[1].substring("/api/v1".length()) : c[1];
            Endpoint trovato = null;
            for (Endpoint ep : endpoint) {
                if (ep.metodo().equals(c[0]) && ep.percorso().matcher(percorso).matches()) {
                    trovato = ep;
                    break;
                }
            }
            if (trovato == null) {
                senzaEndpoint++;
                continue;
            }
            provati.computeIfAbsent(trovato.id(), k -> new LinkedHashSet<>()).add(c[2] + " " + c[3]);
        }

        int totale = 0;
        int mancanti = 0;
        StringBuilder elenco = new StringBuilder();
        for (Map.Entry<String, Set<String>> e : attesi.entrySet()) {
            for (String coppia : e.getValue()) {
                totale++;
                if (!provati.getOrDefault(e.getKey(), Set.of()).contains(coppia)) {
                    mancanti++;
                    elenco.append("  MANCA  ").append(e.getKey()).append("  ").append(coppia).append('\n');
                }
            }
        }
        System.out.println("Endpoint letti da 2.4: " + endpoint.size() + "; coppie endpoint-codice attese: " + totale);
        System.out.println("Verifiche distinte nel registro: " + righe + " (di cui senza endpoint noto, per lo piu' codici trasversali: " + senzaEndpoint + ")");
        System.out.println("Coppie provate: " + (totale - mancanti) + " su " + totale);
        if (mancanti > 0) {
            System.out.print(elenco);
            System.exit(1);
        }
        System.out.println("TUTTO OK: ogni errore elencato in 2.4 e' provato da almeno un test con stato e codice.");
    }
}
