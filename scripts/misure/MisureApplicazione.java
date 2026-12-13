import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Misure formali sull'applicazione in esecuzione (INF/01): (c) costo di BCrypt e dell'accesso, (d) tempo di
 * andata e ritorno, dimensione delle risposte, effetto del pool di connessioni, (e) concorrenza fra processi separati.
 * Solo JDK, nessuna dipendenza (per BCrypt direttamente si carica, con un caricatore di classi, il jar già presente nella
 * cache di Maven del progetto: {@code spring-security-crypto}).
 *
 * <p>L'applicazione deve girare su uno schema {@code _test} con i dati sintetici (vedi docs/03-test/come-lanciare-le-prove.md), per esempio:
 * {@code ./mvnw spring-boot:run "-Dspring-boot.run.arguments=--spring.datasource.url=$env:BIBLIOTECA_TEST_DB_URL --server.port=8081"}.
 * Non usare mai l'applicazione che gira sui dati veri: la misura (e) crea prestiti e prenotazioni. Serve la variabile d'ambiente
 * BIBLIOTECA_PASSWORD_DEMO (password degli account sintetici, scritta nell'intestazione di dati-sintetici.sql).
 *
 * <p>Uso: {@code java scripts/misure/MisureApplicazione.java COMANDO [URL_BASE] [CARTELLA_USCITA]} con COMANDO =
 * {@code accesso}, {@code comunicazione}, {@code concorrenza}, {@code tutto}. Predefiniti: http://localhost:8081,
 * docs/03-test/misure. Il comando {@code concorrenza} compila questo stesso file in una cartella temporanea e avvia N processi
 * {@code java} separati (il modo {@code client}); va lanciato dalla radice del repository.
 */
public class MisureApplicazione {

    /** La password degli account sintetici non sta in nessun file: si legge dall'ambiente (il valore è nell'intestazione di dati-sintetici.sql). */
    static final String PASSWORD = System.getenv("BIBLIOTECA_PASSWORD_DEMO");
    static final String OPERATORE = "operatore@sintetici.example";
    static String base = "http://localhost:8081";
    static Path uscita = Path.of("docs/03-test/misure");

    // ------------------------------------------------------------------ main

    public static void main(String[] a) throws Exception {
        String comando = a.length > 0 ? a[0] : "tutto";
        if (PASSWORD == null || PASSWORD.isBlank()) {
            throw new IllegalStateException("Impostare BIBLIOTECA_PASSWORD_DEMO con la password degli account sintetici (intestazione di src/main/resources/db/dati-sintetici.sql)");
        }
        if (comando.equals("client")) {
            client(a);
            return;
        }
        if (a.length > 1) {
            base = a[1].replaceAll("/$", "");
        }
        if (a.length > 2) {
            uscita = Path.of(a[2]);
        }
        Files.createDirectories(uscita);
        System.out.println("# Ambiente: " + System.getProperty("os.name") + " " + System.getProperty("os.version") + ", JDK " + System.getProperty("java.version")
                + ", " + Runtime.getRuntime().availableProcessors() + " processori logici; applicazione: " + base);
        switch (comando) {
            case "accesso" -> accesso();
            case "comunicazione" -> comunicazione();
            case "concorrenza" -> concorrenza();
            case "tutto" -> {
                accesso();
                comunicazione();
                concorrenza();
            }
            default -> throw new IllegalArgumentException("comando sconosciuto: " + comando);
        }
    }

    // ------------------------------------------------------------------ HTTP minimo, senza gestione automatica dei cookie

    static HttpClient nuovoClient() {
        return HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10)).build();
    }

    record Risposta(int stato, String corpo, long nanosecondi, String token, int byteCorpo) {
    }

    static String xsrf(HttpClient c) throws Exception {
        HttpResponse<String> r = c.send(HttpRequest.newBuilder(URI.create(base + "/accesso")).GET().build(), HttpResponse.BodyHandlers.ofString());
        for (String h : r.headers().allValues("Set-Cookie")) {
            if (h.startsWith("XSRF-TOKEN=")) {
                return h.substring("XSRF-TOKEN=".length()).split(";")[0];
            }
        }
        throw new IllegalStateException("nessun cookie XSRF-TOKEN");
    }

    static Risposta chiama(HttpClient c, String metodo, String percorso, String corpo, String xsrf, String token) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + percorso)).timeout(Duration.ofSeconds(60));
        StringBuilder cookie = new StringBuilder();
        if (xsrf != null) {
            cookie.append("XSRF-TOKEN=").append(xsrf);
        }
        if (token != null) {
            cookie.append(cookie.length() > 0 ? "; " : "").append("BIBLIOTECA_TOKEN=").append(token);
        }
        if (cookie.length() > 0) {
            b.header("Cookie", cookie.toString());
        }
        if (metodo.equals("GET")) {
            b.GET();
        } else {
            b.header("Content-Type", "application/json").header("X-XSRF-TOKEN", xsrf).method(metodo, HttpRequest.BodyPublishers.ofString(corpo == null ? "" : corpo));
        }
        long t0 = System.nanoTime();
        HttpResponse<byte[]> r = c.send(b.build(), HttpResponse.BodyHandlers.ofByteArray());
        long t1 = System.nanoTime();
        String nuovoToken = null;
        for (String h : r.headers().allValues("Set-Cookie")) {
            if (h.startsWith("BIBLIOTECA_TOKEN=")) {
                nuovoToken = h.substring("BIBLIOTECA_TOKEN=".length()).split(";")[0];
            }
        }
        return new Risposta(r.statusCode(), new String(r.body(), StandardCharsets.UTF_8), t1 - t0, nuovoToken, r.body().length);
    }

    static Risposta accedi(HttpClient c, String xsrf, String email, String password) throws Exception {
        return chiama(c, "POST", "/api/v1/autenticazione/accesso", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}", xsrf, null);
    }

    // ------------------------------------------------------------------ statistiche

    static double mediana(List<Long> v) {
        List<Long> s = new ArrayList<>(v);
        Collections.sort(s);
        int n = s.size();
        return (n % 2 == 1 ? s.get(n / 2) : (s.get(n / 2 - 1) + s.get(n / 2)) / 2.0) / 1e6;
    }

    static double percentile(List<Long> v, double p) {
        List<Long> s = new ArrayList<>(v);
        Collections.sort(s);
        return s.get(Math.max(0, (int) Math.ceil(p * s.size()) - 1)) / 1e6;
    }

    static String it(double v) {
        return String.format("%.3f", v).replace('.', ',');
    }

    // ------------------------------------------------------------------ (c) BCrypt e accesso

    static void accesso() throws Exception {
        System.out.println("\n# (c) Costo di BCrypt e tempo di un accesso");
        StringBuilder csv = new StringBuilder("misura;ripetizioni;mediana_ms;p95_ms;nota\n");
        int risc = 5;
        int rip = 40;

        // BCrypt direttamente: il jar è quello già usato dal progetto (cache di Maven)
        Path jar = trovaJarCrypto();
        System.out.println("BCrypt dal jar " + jar.getFileName() + " (fattore usato dal codice: 10, ConfigurazioneCifratura)");
        try (java.net.URLClassLoader cl = new java.net.URLClassLoader(new java.net.URL[] { jar.toUri().toURL() })) {
            Class<?> bcrypt = Class.forName("org.springframework.security.crypto.bcrypt.BCrypt", true, cl);
            var gensalt = bcrypt.getMethod("gensalt", int.class);
            var hashpw = bcrypt.getMethod("hashpw", String.class, String.class);
            var checkpw = bcrypt.getMethod("checkpw", String.class, String.class);
            for (int fattore : new int[] { 8, 10, 12 }) {
                int n = fattore == 12 ? 15 : 30;
                List<Long> v = new ArrayList<>();
                for (int i = 0; i < n + 3; i++) {
                    long t0 = System.nanoTime();
                    hashpw.invoke(null, PASSWORD, gensalt.invoke(null, fattore));
                    long t1 = System.nanoTime();
                    if (i >= 3) {
                        v.add(t1 - t0);
                    }
                }
                csv.append("hash BCrypt fattore ").append(fattore).append(';').append(n).append(';').append(it(mediana(v))).append(';').append(it(percentile(v, 0.95)))
                        .append(";una chiamata alla libreria, un solo thread\n");
                System.out.printf("hash BCrypt, fattore %2d: mediana %8s ms, p95 %8s ms (%d ripetizioni)%n", fattore, it(mediana(v)), it(percentile(v, 0.95)), n);
            }
            String hash = String.valueOf(hashpw.invoke(null, PASSWORD, gensalt.invoke(null, 10)));
            List<Long> v = new ArrayList<>();
            for (int i = 0; i < 33; i++) {
                long t0 = System.nanoTime();
                checkpw.invoke(null, PASSWORD, hash);
                long t1 = System.nanoTime();
                if (i >= 3) {
                    v.add(t1 - t0);
                }
            }
            csv.append("verifica BCrypt fattore 10;30;").append(it(mediana(v))).append(';').append(it(percentile(v, 0.95))).append(";checkpw\n");
            System.out.printf("verifica BCrypt, fattore 10: mediana %8s ms, p95 %8s ms%n", it(mediana(v)), it(percentile(v, 0.95)));
        }

        // accesso lato client, scomposto per differenza
        HttpClient c = nuovoClient();
        String x = xsrf(c);
        List<Long> giusto = new ArrayList<>();
        List<Long> errata = new ArrayList<>();
        List<Long> inesistente = new ArrayList<>();
        List<Long> sessione = new ArrayList<>();
        String token = null;
        for (int i = 0; i < risc + rip; i++) {
            Risposta r = accedi(c, x, "utente" + (2000 + i) + "@sintetici.example", PASSWORD);
            controlla(r, 200, "accesso");
            token = r.token();
            Risposta e = accedi(c, x, "utente" + (2000 + i) + "@sintetici.example", "password-sbagliata-1");
            controlla(e, 401, "accesso con password errata");
            Risposta n = accedi(c, x, "nessuno" + i + "@sintetici.example", PASSWORD);
            controlla(n, 401, "accesso con email inesistente");
            Risposta s = chiama(c, "GET", "/api/v1/autenticazione/sessione", null, x, token);
            controlla(s, 200, "sessione");
            if (i >= risc) {
                giusto.add(r.nanosecondi());
                errata.add(e.nanosecondi());
                inesistente.add(n.nanosecondi());
                sessione.add(s.nanosecondi());
            }
        }
        riga(csv, "POST accesso corretto (200)", giusto, "BCrypt + ricerca dell'utente + emissione del token");
        riga(csv, "POST accesso con password errata (401)", errata, "BCrypt + ricerca dell'utente, senza token");
        riga(csv, "POST accesso con email inesistente (401)", inesistente, "se uguale al caso precedente c'e' un confronto fittizio contro l'enumerazione degli account");
        riga(csv, "GET sessione con token (200)", sessione, "nessun BCrypt: costo della sola richiesta autenticata");
        double bcryptStimato = mediana(giusto) - mediana(sessione);
        System.out.printf("Scomposizione (mediane): accesso %s ms - sessione %s ms = %s ms attribuibili a BCrypt, ricerca utente ed emissione del token%n",
                it(mediana(giusto)), it(mediana(sessione)), it(bcryptStimato));
        csv.append("differenza accesso - sessione;;").append(it(bcryptStimato)).append(";;BCrypt + ricerca dell'utente + token (per differenza di mediane)\n");

        // throughput: CPU-bound (accesso) contro bound dal database (ricerca)
        System.out.println("\nThroughput per numero di client concorrenti (10 s ciascuno):");
        StringBuilder carico = new StringBuilder("carico;client;richieste;richieste_al_secondo;mediana_ms;p95_ms\n");
        for (int client : new int[] { 1, 2, 4, 8, 16, 32 }) {
            caricoDi("accesso", client, 10, carico);
        }
        Files.writeString(uscita.resolve("accesso.csv"), csv.toString(), StandardCharsets.UTF_8);
        Files.writeString(uscita.resolve("carico-accesso.csv"), carico.toString(), StandardCharsets.UTF_8);
    }

    static void controlla(Risposta r, int atteso, String cosa) {
        if (r.stato() != atteso) {
            throw new IllegalStateException(cosa + ": stato " + r.stato() + " invece di " + atteso + ": " + r.corpo());
        }
    }

    static void riga(StringBuilder csv, String nome, List<Long> v, String nota) {
        csv.append(nome).append(';').append(v.size()).append(';').append(it(mediana(v))).append(';').append(it(percentile(v, 0.95))).append(';').append(nota).append('\n');
        System.out.printf("%-42s mediana %9s ms, p95 %9s ms (%d ripetizioni)%n", nome, it(mediana(v)), it(percentile(v, 0.95)), v.size());
    }

    static Path trovaJarCrypto() throws IOException {
        Path m2 = Path.of(System.getProperty("user.home"), ".m2", "repository", "org", "springframework", "security", "spring-security-crypto");
        try (var s = Files.walk(m2)) {
            return s.filter(p -> p.getFileName().toString().matches("spring-security-crypto-[0-9.]+\\.jar")).sorted().reduce((x, y) -> y)
                    .orElseThrow(() -> new IllegalStateException("spring-security-crypto non trovato in " + m2 + " (eseguire una volta .\\mvnw.cmd test)"));
        }
    }

    /** Carico per {@code secondi} con {@code client} thread; per «accesso» ogni richiesta è un accesso, altrimenti un GET. */
    static void caricoDi(String tipo, int client, int secondi, StringBuilder csv) throws Exception {
        ConcurrentLinkedQueue<Long> tempi = new ConcurrentLinkedQueue<>();
        AtomicBoolean fine = new AtomicBoolean(false);
        List<Thread> th = new ArrayList<>();
        HttpClient c0 = nuovoClient();
        String x = xsrf(c0);
        for (int t = 0; t < client; t++) {
            int id = t;
            Thread th1 = new Thread(() -> {
                try {
                    HttpClient c = nuovoClient();
                    int i = 0;
                    while (!fine.get()) {
                        Risposta r = tipo.equals("accesso") ? accedi(c, x, "utente" + (1500 + id * 40 + (i++ % 40)) + "@sintetici.example", PASSWORD)
                                : chiama(c, "GET", tipo, null, null, null);
                        if (r.stato() != 200) {
                            throw new IllegalStateException("stato " + r.stato());
                        }
                        tempi.add(r.nanosecondi());
                    }
                } catch (Exception e) {
                    System.out.println("thread " + id + ": " + e);
                }
            });
            th.add(th1);
        }
        long t0 = System.nanoTime();
        th.forEach(Thread::start);
        Thread.sleep(secondi * 1000L);
        fine.set(true);
        for (Thread t : th) {
            t.join();
        }
        double durata = (System.nanoTime() - t0) / 1e9;
        List<Long> v = new ArrayList<>(tempi);
        csv.append(tipo.equals("accesso") ? "accesso" : tipo).append(';').append(client).append(';').append(v.size()).append(';').append(it(v.size() / durata)).append(';')
                .append(it(mediana(v))).append(';').append(it(percentile(v, 0.95))).append('\n');
        System.out.printf("%-8s %3d client: %6d richieste, %8s al secondo, mediana %8s ms, p95 %8s ms%n", tipo.length() > 8 ? "ricerca" : tipo, client, v.size(),
                it(v.size() / durata), it(mediana(v)), it(percentile(v, 0.95)));
    }

    // ------------------------------------------------------------------ (d) comunicazione

    static void comunicazione() throws Exception {
        System.out.println("\n# (d) Comunicazione client-server");
        StringBuilder csv = new StringBuilder("richiesta;ripetizioni;mediana_ms;p95_ms;byte_risposta;nota\n");
        HttpClient c = nuovoClient();
        String[][] r = {
                { "GET /api/v1/autenticazione/sessione senza accesso (401, nessun database)", "/api/v1/autenticazione/sessione", "percorso minimo: filtri, sicurezza, JSON d'errore" },
                { "GET /api/v1/generi (elenco leggero)", "/api/v1/generi", "una lettura semplice" },
                { "GET /api/v1/spazi (spazi e risorse)", "/api/v1/spazi", "61 risorse" },
                { "GET /api/v1/titoli?q=giardino mare (ricerca)", "/api/v1/titoli?q=giardino%20mare", "FULLTEXT, 20 titoli, disponibilita'" },
                { "GET /api/v1/titoli?criterio=GENERE (genere, 20 titoli)", "/api/v1/titoli?criterio=GENERE&genereId=4", "indice sul genere" },
                { "GET /api/v1/titoli/4321 (scheda)", "/api/v1/titoli/4321", "un titolo con autori e copie" },
                { "GET /catalogo (pagina HTML)", "/catalogo", "Thymeleaf, nessuna API" } };
        int risc = 20;
        int rip = 200;
        for (String[] q : r) {
            List<Long> v = new ArrayList<>();
            int byteRisposta = 0;
            for (int i = 0; i < risc + rip; i++) {
                Risposta x = chiama(c, "GET", q[1], null, null, null);
                byteRisposta = x.byteCorpo();
                if (i >= risc) {
                    v.add(x.nanosecondi());
                }
            }
            csv.append(q[0]).append(';').append(rip).append(';').append(it(mediana(v))).append(';').append(it(percentile(v, 0.95))).append(';').append(byteRisposta).append(';').append(q[2]).append('\n');
            System.out.printf("%-72s mediana %8s ms, p95 %8s ms, %7d byte%n", q[0], it(mediana(v)), it(percentile(v, 0.95)), byteRisposta);
        }
        // dimensione dei JSON e quanto costerebbe il carico di una pagina di 100 titoli
        Risposta cento = chiama(c, "GET", "/api/v1/titoli?q=giardino&dimensione=100", null, null, null);
        csv.append("GET ricerca con dimensione=100;1;").append(it(cento.nanosecondi() / 1e6)).append(";;").append(cento.byteCorpo()).append(";dimensione massima della pagina\n");
        System.out.printf("ricerca con dimensione=100: %s ms, %d byte%n", it(cento.nanosecondi() / 1e6), cento.byteCorpo());

        // pool di connessioni: nessuna impostazione nel progetto, quindi i dieci connessioni predefiniti di Hikari
        System.out.println("\nEffetto del pool di connessioni (Hikari: nessuna impostazione nel progetto = 10 connessioni): ricerca FULLTEXT sotto carico, 10 s per livello");
        StringBuilder carico = new StringBuilder("carico;client;richieste;richieste_al_secondo;mediana_ms;p95_ms\n");
        for (int client : new int[] { 1, 2, 5, 10, 20, 40, 80 }) {
            caricoDi("/api/v1/titoli?q=giardino%20mare", client, 10, carico);
        }
        Files.writeString(uscita.resolve("comunicazione.csv"), csv.toString(), StandardCharsets.UTF_8);
        Files.writeString(uscita.resolve("carico-ricerca.csv"), carico.toString(), StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ (e) concorrenza con più processi

    static final Pattern ID_RISORSA = Pattern.compile("\\{\"id\":(\\d+),\"codice\":\"(L\\d+)\"");

    static void concorrenza() throws Exception {
        System.out.println("\n# (e) Concorrenza con piu' processi (un processo java per client)");
        Path classi = Files.createTempDirectory("misure-classi-");
        Path sorgente = Path.of("scripts/misure/MisureApplicazione.java");
        Process javac = new ProcessBuilder("javac", "-d", classi.toString(), sorgente.toString()).inheritIO().start();
        if (javac.waitFor() != 0) {
            throw new IllegalStateException("javac non riesce a compilare " + sorgente + " (lanciare dalla radice del repository)");
        }
        HttpClient c = nuovoClient();
        String x = xsrf(c);
        Risposta op = accedi(c, x, OPERATORE, PASSWORD);
        controlla(op, 200, "accesso dell'operatore");
        String tokenOp = op.token();
        Map<String, Integer> risorse = new LinkedHashMap<>();
        Matcher m = ID_RISORSA.matcher(chiama(c, "GET", "/api/v1/spazi", null, null, null).corpo());
        while (m.find()) {
            risorse.put(m.group(2), Integer.parseInt(m.group(1)));
        }
        int spazioLettura = Integer.parseInt(chiama(c, "GET", "/api/v1/spazi", null, null, null).corpo().replaceAll("^\\[\\{\"id\":(\\d+).*$", "$1"));
        LocalDate giorno = LocalDate.now().plusDays(2);
        List<LocalDate> giorni = new ArrayList<>();
        while (giorni.size() < 5) {
            if (giorno.getDayOfWeek() != DayOfWeek.SUNDAY) {
                giorni.add(giorno);
            }
            giorno = giorno.plusDays(1);
        }
        int[] livelli = { 2, 8, 32 };
        int giri = 5;
        StringBuilder grezzi = new StringBuilder("scenario;processi;giro;processo;stato;codice;latenza_ms;ritardo_di_partenza_ms\n");
        StringBuilder riepilogo = new StringBuilder("scenario;processi;giri;giri_con_un_solo_successo;successi_totali;rifiuti_attesi;altri_esiti;"
                + "latenza_mediana_ms;latenza_p95_ms;latenza_max_ms;durata_mediana_giro_ms\n");
        int copiaSuccessiva = 24990;
        int utenteBase = 2000;
        int posto = 0;
        for (String scenario : new String[] { "prestito della stessa copia", "prenotazione dello stesso posto" }) {
            boolean prestito = scenario.startsWith("prestito");
            System.out.println("\n" + scenario);
            for (int n : livelli) {
                List<Long> latenze = new ArrayList<>();
                List<Long> durate = new ArrayList<>();
                int unSolo = 0;
                int successi = 0;
                int attesi = 0;
                int altri = 0;
                Map<String, Integer> codici = new TreeMap<>();
                for (int giro = 1; giro <= giri; giro++) {
                    String corpoComune;
                    List<String[]> clienti = new ArrayList<>();   // {email, corpo}
                    if (prestito) {
                        String copia = null;
                        while (copia == null) {
                            String codice = String.format("INV-%06d", copiaSuccessiva--);
                            String r = chiama(c, "GET", "/api/v1/copie?codiceInventario=" + codice, null, x, tokenOp).corpo();
                            if (r.contains("\"inPrestito\":false") && r.contains("\"ritirata\":false")) {
                                copia = codice;
                            }
                        }
                        for (int i = 0; i < n; i++) {
                            int idUtente = idUtente(c, x, tokenOp, utenteBase + i + (giro - 1) * 33 + (n == 32 ? 200 : n == 8 ? 100 : 0));
                            clienti.add(new String[] { OPERATORE, "{\"utenteId\":" + idUtente + ",\"codiceInventario\":\"" + copia + "\"}" });
                        }
                    } else {
                        // un posto libero nella fascia (i dati sintetici hanno già prenotazioni nei giorni vicini): lo dice l'API di disponibilità
                        int risorsaId = -1;
                        LocalDate d = null;
                        int ora = 0;
                        while (risorsaId < 0) {
                            d = giorni.get(posto % giorni.size());
                            ora = 9 + (posto / giorni.size()) % 10;
                            posto++;
                            String libere = chiama(c, "GET", "/api/v1/disponibilita/risorse?spazioId=" + spazioLettura + "&inizioFascia=" + d + "T" + String.format("%02d", ora) + ":00:00",
                                    null, null, null).corpo();
                            Matcher libera = Pattern.compile("\"id\":(\\d+)").matcher(libere);
                            if (libera.find()) {
                                risorsaId = Integer.parseInt(libera.group(1));
                            }
                        }
                        corpoComune = "{\"risorsaId\":" + risorsaId + ",\"inizioFascia\":\"" + d + "T" + String.format("%02d", ora) + ":00:00\"}";
                        for (int i = 0; i < n; i++) {
                            clienti.add(new String[] { "utente" + (utenteBase + 300 + i + (giro - 1) * 33 + (n == 32 ? 200 : n == 8 ? 100 : 0)) + "@sintetici.example", corpoComune });
                        }
                    }
                    long partenza = System.currentTimeMillis() + 5000 + 300L * n;
                    List<Process> processi = new ArrayList<>();
                    for (String[] cl : clienti) {
                        Process p = new ProcessBuilder("java", "-cp", classi.toString(), "MisureApplicazione", "client", base, prestito ? "POST /api/v1/prestiti" : "POST /api/v1/prenotazioni",
                                cl[0], PASSWORD, java.util.Base64.getEncoder().encodeToString(cl[1].getBytes(StandardCharsets.UTF_8)), String.valueOf(partenza)).redirectErrorStream(true).start();
                        processi.add(p);
                    }
                    int successiGiro = 0;
                    long ultimaRisposta = 0;
                    int idx = 0;
                    for (Process p : processi) {
                        idx++;
                        String linea = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                        p.waitFor();
                        String[] f = linea.lines().filter(l -> l.startsWith("ESITO;")).findFirst().orElse("ESITO;-1;ERRORE;0;0;0").split(";");
                        int stato = Integer.parseInt(f[1]);
                        String codice = f[2];
                        long latenza = Long.parseLong(f[3]);
                        long ritardo = Long.parseLong(f[4]);
                        long fine = Long.parseLong(f[5]);
                        grezzi.append(scenario).append(';').append(n).append(';').append(giro).append(';').append(idx).append(';').append(stato).append(';').append(codice).append(';')
                                .append(latenza).append(';').append(ritardo).append('\n');
                        latenze.add(latenza * 1_000_000L);
                        ultimaRisposta = Math.max(ultimaRisposta, fine);
                        codici.merge(stato + " " + codice, 1, Integer::sum);
                        if (stato == 201) {
                            successiGiro++;
                        } else if (stato == 409 && codice.equals(prestito ? "COPIA_GIA_IN_PRESTITO" : "RISORSA_GIA_PRENOTATA")) {
                            attesi++;
                        } else {
                            altri++;
                        }
                    }
                    durate.add((ultimaRisposta - partenza) * 1_000_000L);
                    successi += successiGiro;
                    if (successiGiro == 1) {
                        unSolo++;
                    }
                }
                riepilogo.append(scenario).append(';').append(n).append(';').append(giri).append(';').append(unSolo).append(';').append(successi).append(';').append(attesi).append(';').append(altri)
                        .append(';').append(it(mediana(latenze))).append(';').append(it(percentile(latenze, 0.95))).append(';').append(it(Collections.max(latenze) / 1e6)).append(';')
                        .append(it(mediana(durate))).append('\n');
                System.out.printf("  %2d processi x %d giri: giri con un solo successo %d/%d, successi %d, rifiuti attesi %d, altri esiti %d %s; latenza mediana %s ms, p95 %s ms, max %s ms%n",
                        n, giri, unSolo, giri, successi, attesi, altri, codici, it(mediana(latenze)), it(percentile(latenze, 0.95)), it(Collections.max(latenze) / 1e6));
            }
        }
        Files.writeString(uscita.resolve("concorrenza-grezzi.csv"), grezzi.toString(), StandardCharsets.UTF_8);
        Files.writeString(uscita.resolve("concorrenza-riepilogo.csv"), riepilogo.toString(), StandardCharsets.UTF_8);
    }

    static final Map<Integer, Integer> CACHE_ID = new java.util.HashMap<>();

    static int idUtente(HttpClient c, String x, String token, int numero) throws Exception {
        return CACHE_ID.computeIfAbsent(numero, k -> {
            try {
                String r = chiama(c, "GET", "/api/v1/utenti?q=SINT" + String.format("%012d", k), null, x, token).corpo();
                Matcher m = Pattern.compile("\"id\":(\\d+)").matcher(r);
                m.find();
                return Integer.parseInt(m.group(1));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /**
     * Un processo client: accede, aspetta l'istante comune di partenza e invia una sola richiesta. Stampa
     * {@code ESITO;stato;codice;latenza_ms;ritardo_di_partenza_ms;istante_fine_epoch_ms}.
     */
    static void client(String[] a) throws Exception {
        base = a[1];
        String[] richiesta = a[2].split(" ");
        HttpClient c = nuovoClient();
        String x = xsrf(c);
        Risposta ac = accedi(c, x, a[3], a[4]);
        if (ac.stato() != 200) {
            System.out.println("ESITO;" + ac.stato() + ";ACCESSO_FALLITO;0;0;" + System.currentTimeMillis());
            return;
        }
        long partenza = Long.parseLong(a[6]);
        long attesa = partenza - System.currentTimeMillis();
        if (attesa > 2) {
            Thread.sleep(attesa - 2);
        }
        while (System.currentTimeMillis() < partenza) {
            Thread.onSpinWait();
        }
        long effettiva = System.currentTimeMillis();
        String corpo = new String(java.util.Base64.getDecoder().decode(a[5]), StandardCharsets.UTF_8);   // in base64: i doppi apici non sopravvivono alla riga di comando di Windows
        Risposta r = chiama(c, richiesta[0], richiesta[1], corpo, x, ac.token());
        Matcher m = Pattern.compile("\"codice\":\"([A-Z_]+)\"").matcher(r.corpo());
        String codice = m.find() ? m.group(1) : "-";
        System.out.println("ESITO;" + r.stato() + ";" + codice + ";" + Math.round(r.nanosecondi() / 1e6) + ";" + (effettiva - partenza) + ";" + System.currentTimeMillis());
    }
}
