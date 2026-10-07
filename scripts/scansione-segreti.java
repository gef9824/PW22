import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Scansione dei segreti nell'intero repository e in tutta la cronologia di Git, senza dipendenze (solo il JDK e il comando git).
 * Uso, dalla radice del progetto:   java scripts/scansione-segreti.java
 *
 * Esamina ogni riga AGGIUNTA in ogni commit di ogni ramo (git log --all -p) e le riga dei file attuali, cercando:
 * assegnazioni di password, chiavi e token con un valore che non e' un segnaposto; chiavi e token con un formato noto
 * (GitHub, AWS, Slack, JWT, chiavi private); stringhe Base64 lunghe; hash BCrypt; indirizzi JDBC con le credenziali; e file
 * che per nome contengono segreti (.env, .pem, .key, application-local.properties...).
 *
 * IMPORTANTE: lo script non stampa MAI il valore trovato: solo categoria, file, commit e numero di riga. Il giudizio finale
 * (falso positivo o no) si da' aprendo il punto indicato.
 */
public class scansione_segreti {

    record Regola(String categoria, Pattern modello, boolean controllaValore) {
    }

    static final List<Regola> REGOLE = List.of(
            new Regola("assegnazione di password, chiave o token", Pattern.compile(
                    "(?i)\\b(pass(?:word)?|passwd|pwd|secret|api[_-]?key|token|chiave(?:[-_.]?jwt)?|jwt[-_.]?key|private[-_.]?key)\\b[\"']?\\s*[=:]\\s*[\"']?([^\\s\"',;)]{6,})"), true),
            new Regola("token con formato noto", Pattern.compile(
                    "\\b(ghp_[A-Za-z0-9]{20,}|gho_[A-Za-z0-9]{20,}|github_pat_[A-Za-z0-9_]{20,}|AKIA[0-9A-Z]{16}|xox[baprs]-[A-Za-z0-9-]{10,}|sk-[A-Za-z0-9]{20,})\\b"), false),
            new Regola("chiave privata", Pattern.compile("-----BEGIN (?:RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----"), false),
            new Regola("token JWT", Pattern.compile("\\beyJ[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{5,}"), false),
            new Regola("credenziali in un indirizzo", Pattern.compile("(?i)(?:jdbc:[a-z]+://[^\\s\"']*[?&;](?:password|pwd)=[^\\s\"'&;]+|://[^/\\s:@\"']+:[^/\\s@\"']+@[A-Za-z0-9.-]+)"), false),
            new Regola("hash BCrypt", Pattern.compile("\\$2[aby]\\$\\d\\d\\$[./A-Za-z0-9]{53}"), false),
            new Regola("stringa Base64 lunga", Pattern.compile("(?<![A-Za-z0-9+/=_-])[A-Za-z0-9+/]{40,}={0,2}(?![A-Za-z0-9+/=_-])"), true));

    /** La password fittizia degli account dimostrativi, dichiarata nell'intestazione di dati-dimostrativi.sql: si elenca a parte. */
    static final String PASSWORD_DI_SVILUPPO = "PasswordDemo1";

    static final Pattern FILE_A_RISCHIO = Pattern.compile(
            "(?i)(^|/)(\\.env(\\..*)?|.*\\.(pem|key|p12|pfx|jks|keystore)|id_rsa|id_ed25519|application-local\\.properties|.*secret.*|.*credenziali.*)$");

    /** Valori che non sono segreti: segnaposto, riferimenti a variabili, nomi di variabili o di costanti nel codice. */
    static boolean valoreBanale(String v) {
        String s = v.replaceAll("[\"'`]", "");
        if (s.startsWith("${") || s.startsWith("$") || s.startsWith("<") || s.startsWith("%") || s.startsWith("@") || s.startsWith("#{")) {
            return true;
        }
        if (s.contains("<") || s.contains(">")) {
            return true; // testo di una pagina o markup, non un valore
        }
        if (s.matches("(?i)(cambiami|password|passwd|segnaposto|xxx+|\\*+|null|true|false|none|changeme|example|esempio|vuoto|omessa|<omessa>)")) {
            return true;
        }
        // un nome di variabile, di campo, di metodo o di tipo: niente cifre e niente simboli, oppure termina con una chiamata
        if (s.matches("[A-Za-z_][A-Za-z_.]*(\\(.*)?") && !s.matches(".*\\d.*")) {
            return true;
        }
        // Base64 lunga ma e' un percorso, un nome di classe o una riga di codice
        if (s.contains("/") && s.matches(".*[./]{2,}.*|.*\\.[a-z]{2,4}") ) {
            return true;
        }
        // codice: contiene punti e virgola, parentesi, o e' un'espressione
        if (s.matches(".*[(){}\\[\\]].*")) {
            return true;
        }
        return false;
    }

    static boolean ricoprePerBase64(String v) {
        // una Base64 vera ha lettere maiuscole, minuscole e cifre mescolate; i nomi lunghi in camelCase o con trattini no
        boolean maiuscole = v.matches(".*[A-Z].*");
        boolean minuscole = v.matches(".*[a-z].*");
        boolean cifre = v.matches(".*\\d.*");
        return maiuscole && minuscole && cifre;
    }

    static final Map<String, TreeSet<String>> TROVATI = new LinkedHashMap<>();

    static void segnala(String categoria, String file, String commit, int riga) {
        TROVATI.computeIfAbsent(categoria + " | " + file, k -> new TreeSet<>()).add(commit + (riga > 0 ? ":" + riga : ""));
    }

    static void controllaRiga(String testo, String file, String commit, int riga) {
        if (file.endsWith(".svg")) {
            return; // immagini vettoriali: i dati dei tracciati sembrano Base64
        }
        if (testo.matches("\\s*(?:@\\w+\\s+)?(?:public |private |protected |static |final )*(?:void|class|record|enum|interface)\\b.*")
                || testo.contains("ALFABETO")) {
            return; // dichiarazioni di codice (nomi di metodo lunghi, alfabeto del generatore di password)
        }
        if (testo.contains(PASSWORD_DI_SVILUPPO)) {
            segnala("password di sviluppo dichiarata (dati dimostrativi, solo test e prove)", file, commit, riga);
        }
        if (testo.length() > 2000) {
            testo = testo.substring(0, 2000);
        }
        for (Regola r : REGOLE) {
            Matcher m = r.modello().matcher(testo);
            while (m.find()) {
                if (r.controllaValore()) {
                    String valore = m.groupCount() >= 2 ? m.group(2) : m.group();
                    if (valoreBanale(valore)) {
                        continue;
                    }
                    if (r.categoria().startsWith("stringa Base64") && !ricoprePerBase64(valore)) {
                        continue;
                    }
                    if (r.categoria().startsWith("assegnazione") && !valore.matches(".*[0-9].*") && valore.length() < 12) {
                        continue;
                    }
                }
                segnala(r.categoria(), file, commit, riga);
            }
        }
    }

    static List<String> git(String... argomenti) throws Exception {
        List<String> comando = new ArrayList<>();
        comando.add("git");
        comando.add("-c");
        comando.add("core.quotepath=false");
        for (String a : argomenti) {
            comando.add(a);
        }
        Process p = new ProcessBuilder(comando).redirectErrorStream(false).start();
        List<String> righe = new ArrayList<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String riga;
            while ((riga = r.readLine()) != null) {
                righe.add(riga);
            }
        }
        p.waitFor();
        return righe;
    }

    public static void main(String[] argomenti) throws Exception {
        int commit = git("rev-list", "--all").size();
        System.out.println("Commit esaminati: " + commit + " (tutti i rami)");

        // 1. tutte le righe aggiunte in tutta la cronologia
        List<String> storia = git("log", "--all", "--no-color", "-p", "-U0", "--format=@@COMMIT %h", "--no-ext-diff");
        String corrente = "";
        String file = "";
        int riga = 0;
        boolean binario = false;
        int righeEsaminate = 0;
        for (String l : storia) {
            if (l.startsWith("@@COMMIT ")) {
                corrente = l.substring(9);
            } else if (l.startsWith("diff --git ")) {
                int i = l.lastIndexOf(" b/");
                file = i >= 0 ? l.substring(i + 3) : l;
                binario = false;
            } else if (l.startsWith("Binary files")) {
                binario = true;
            } else if (l.startsWith("@@ ")) {
                Matcher m = Pattern.compile("\\+(\\d+)").matcher(l);
                riga = m.find() ? Integer.parseInt(m.group(1)) - 1 : 0;
            } else if (l.startsWith("+") && !l.startsWith("+++")) {
                riga++;
                if (!binario) {
                    righeEsaminate++;
                    controllaRiga(l.substring(1), file, corrente, riga);
                }
            }
        }
        System.out.println("Righe aggiunte esaminate nella cronologia: " + righeEsaminate);

        // 2. i nomi dei file che per nome possono contenere segreti, in qualunque commit
        for (String l : git("log", "--all", "--no-color", "--name-only", "--format=@@COMMIT %h")) {
            if (l.startsWith("@@COMMIT ")) {
                corrente = l.substring(9);
            } else if (!l.isBlank() && FILE_A_RISCHIO.matcher(l).find()) {
                segnala("file a rischio per nome", l, corrente, 0);
            }
        }

        // 3. i file ignorati ma presenti nella cartella di lavoro non devono essere tracciati
        List<String> tracciati = git("ls-files");
        System.out.println("File tracciati ora: " + tracciati.size());
        for (String t : tracciati) {
            if (FILE_A_RISCHIO.matcher(t).find()) {
                segnala("file tracciato a rischio per nome", t, "HEAD", 0);
            }
        }

        if (TROVATI.isEmpty()) {
            System.out.println("\nNESSUN SEGNALE.");
            return;
        }
        System.out.println("\nSEGNALI (nessun valore e' stampato: apri il file al commit indicato per giudicare):");
        for (Map.Entry<String, TreeSet<String>> e : TROVATI.entrySet()) {
            System.out.println("- " + e.getKey() + "  [" + String.join(", ", e.getValue()) + "]");
        }
    }
}
