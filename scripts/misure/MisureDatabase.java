import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Misure formali sul database (passo 4.5, INF/01): (a) tempo delle ricerche e dei KPI con e senza l'indice interessato, con
 * EXPLAIN ANALYZE; (b) dimensione di dati e indici per tabella e rapporto tra letture logiche e letture da disco del buffer
 * pool a cache fredda e calda. Solo JDK e il client {@code mysql}; nessuna dipendenza.
 *
 * <p>Gira SOLO su uno schema che finisce in {@code _test} con i dati sintetici
 * ({@code ./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma}). Gli indici tolti per la misura
 * vengono sempre rimessi (blocco finally e controllo a inizio e fine); la tabella di riempimento della cache fredda si
 * elimina in ogni caso. Variabili d'ambiente: BIBLIOTECA_DB_UTENTE, BIBLIOTECA_DB_PASSWORD, BIBLIOTECA_TEST_DB_URL.
 *
 * <p>Uso: {@code java scripts/misure/MisureDatabase.java [CARTELLA_USCITA] [ripetizioni] [riscaldamento]}
 * (predefiniti: docs/03-test/misure, 20, 3). Scrive indici-grezzi.csv, indici-riepilogo.csv, indici-explain.txt,
 * memorizzazione-tabelle.csv e memorizzazione-buffer-pool.csv.
 *
 * <p>Metodo: ogni interrogazione e' eseguita dentro una sola sessione {@code mysql}; il tempo e' preso dal server con
 * {@code SYSDATE(6)} prima e dopo l'istruzione {@code SELECT COUNT(*) INTO @n FROM (interrogazione) q} (il risultato non
 * viaggia verso il client: si misura il lavoro del database, non la rete). Prima delle misure si fanno le esecuzioni di
 * riscaldamento; se la prima supera 1 s le ripetizioni scendono a 5.
 */
public class MisureDatabase {

    static String utente;
    static String schema;
    static int ripetizioni = 20;
    static int riscaldamento = 3;
    static Path uscita;

    record Caso(String nome, String domanda, String sqlCon, String sqlSenza, String comeSenza, String indice, String drop, String ripristina) {
    }

    static final String OGGI = "CURDATE()";
    static final String DA = "DATE_SUB(CURDATE(), INTERVAL 12 MONTH)";

    static List<Caso> casi() {
        List<Caso> c = new ArrayList<>();
        c.add(new Caso("ricerca titolo per parole", "Ricerca per titolo: «giardino mare»",
                "SELECT t.id FROM titolo t WHERE MATCH(t.titolo) AGAINST ('+giardino* +mare*' IN BOOLEAN MODE) ORDER BY t.titolo, t.id LIMIT 20",
                "SELECT t.id FROM titolo t WHERE t.titolo LIKE '%giardino%' AND t.titolo LIKE '%mare%' ORDER BY t.titolo, t.id LIMIT 20",
                "senza FULLTEXT: LIKE '%…%' (scansione dell'intera tabella)", "ft_titolo", null, null));
        c.add(new Caso("ricerca autore per cognome", "Ricerca per autore: «barbieri» (tabella derivata, come l'applicazione)",
                "SELECT t.id FROM titolo t JOIN (SELECT DISTINCT ta.titolo_id FROM autore a JOIN titolo_autore ta ON ta.autore_id = a.id "
                        + "WHERE MATCH(a.cognome, a.nome) AGAINST ('+barbieri*' IN BOOLEAN MODE)) m ON m.titolo_id = t.id ORDER BY t.titolo, t.id LIMIT 20",
                "SELECT t.id FROM titolo t JOIN (SELECT DISTINCT ta.titolo_id FROM autore a IGNORE INDEX (ix_autore_cognome_nome) "
                        + "JOIN titolo_autore ta ON ta.autore_id = a.id WHERE CONCAT(a.cognome, ' ', a.nome) LIKE '%barbieri%') m ON m.titolo_id = t.id "
                        + "ORDER BY t.titolo, t.id LIMIT 20",
                "senza FULLTEXT: LIKE '%…%' su cognome e nome (scansione di autore)", "ft_autore", null, null));
        c.add(new Caso("ricerca autore, forma IN", "Stessa ricerca scritta con IN (SELECT … MATCH …): la forma scartata nel passo 3.4",
                "SELECT t.id FROM titolo t JOIN (SELECT DISTINCT ta.titolo_id FROM autore a JOIN titolo_autore ta ON ta.autore_id = a.id "
                        + "WHERE MATCH(a.cognome, a.nome) AGAINST ('+barbieri*' IN BOOLEAN MODE)) m ON m.titolo_id = t.id ORDER BY t.titolo, t.id LIMIT 20",
                "SELECT t.id FROM titolo t WHERE t.id IN (SELECT ta.titolo_id FROM autore a JOIN titolo_autore ta ON ta.autore_id = a.id "
                        + "WHERE MATCH(a.cognome, a.nome) AGAINST ('+barbieri*' IN BOOLEAN MODE)) ORDER BY t.titolo, t.id LIMIT 20",
                "stessi indici, forma IN invece della tabella derivata (confronto fra due piani, non fra indici)", "—", null, null));
        c.add(new Caso("ricerca per ISBN", "Ricerca per ISBN esatto",
                "SELECT t.id FROM titolo t WHERE t.isbn = '9788000009001'",
                "SELECT t.id FROM titolo t WHERE t.isbn = '9788000009001'",
                "indice univoco tolto (DROP INDEX)", "uq_titolo_isbn",
                "ALTER TABLE titolo DROP INDEX uq_titolo_isbn", "ALTER TABLE titolo ADD UNIQUE KEY uq_titolo_isbn (isbn)"));
        c.add(new Caso("titoli di un genere", "Titoli di un genere, in ordine alfabetico, prima pagina",
                "SELECT t.id FROM titolo t WHERE t.genere_id = 4 ORDER BY t.titolo, t.id LIMIT 20",
                "SELECT t.id FROM titolo t IGNORE INDEX (ix_titolo_genere) WHERE t.genere_id = 4 ORDER BY t.titolo, t.id LIMIT 20",
                "IGNORE INDEX (l'indice e' richiesto dalla chiave esterna: non si puo' togliere)", "ix_titolo_genere", null, null));
        c.add(new Caso("disponibilita di un titolo", "Copie disponibili di un titolo (Q-03, scheda del titolo)",
                "SELECT COUNT(*) FROM copia c WHERE c.titolo_id = 4321 AND NOT c.ritirata AND NOT EXISTS "
                        + "(SELECT 1 FROM prestito p WHERE p.copia_id = c.id AND p.data_restituzione IS NULL)",
                "SELECT COUNT(*) FROM copia c IGNORE INDEX (ix_copia_titolo_ritirata, uq_copia_inventario) WHERE c.titolo_id = 4321 AND NOT c.ritirata AND NOT EXISTS "
                        + "(SELECT 1 FROM prestito p IGNORE INDEX (ix_prestito_copia_restituzione, ix_prestito_utente_restituzione, uq_prestito_copia_aperto, ix_prestito_ritardo, ix_prestito_inizio) "
                        + "WHERE p.copia_id = c.id AND p.data_restituzione IS NULL)",
                "IGNORE INDEX su copia e prestito (indici richiesti da chiavi esterne)", "ix_copia_titolo_ritirata + ix_prestito_copia_restituzione", null, null));
        c.add(new Caso("KPI 1 utenti attivi", "KPI 1: utenti attivi negli ultimi 12 mesi",
                "SELECT COUNT(*) FROM (SELECT utente_id FROM prestito WHERE data_inizio BETWEEN " + DA + " AND " + OGGI
                        + " UNION SELECT utente_id FROM prenotazione WHERE stato = 'UTILIZZATA' AND inizio_fascia >= " + DA + " AND inizio_fascia < DATE_ADD(" + OGGI + ", INTERVAL 1 DAY)) AS attivi",
                null, "indice tolto (DROP INDEX)", "ix_prestito_inizio",
                "ALTER TABLE prestito DROP INDEX ix_prestito_inizio", "ALTER TABLE prestito ADD KEY ix_prestito_inizio (data_inizio, utente_id, copia_id)"));
        c.add(new Caso("KPI 2 prestiti per mese", "KPI 2: prestiti iniziati per mese, ultimi 12 mesi",
                "SELECT DATE_FORMAT(data_inizio, '%Y-%m') AS mese, COUNT(*) AS n FROM prestito WHERE data_inizio BETWEEN " + DA + " AND " + OGGI + " GROUP BY mese ORDER BY mese",
                null, "indice tolto (DROP INDEX)", "ix_prestito_inizio",
                "ALTER TABLE prestito DROP INDEX ix_prestito_inizio", "ALTER TABLE prestito ADD KEY ix_prestito_inizio (data_inizio, utente_id, copia_id)"));
        c.add(new Caso("KPI 3 prestiti in ritardo", "KPI 3: prestiti aperti e in ritardo",
                "SELECT COALESCE(SUM(data_scadenza < " + OGGI + "), 0), COUNT(*) FROM prestito WHERE data_restituzione IS NULL",
                null, "indice tolto (DROP INDEX)", "ix_prestito_ritardo",
                "ALTER TABLE prestito DROP INDEX ix_prestito_ritardo", "ALTER TABLE prestito ADD KEY ix_prestito_ritardo (data_restituzione, data_scadenza)"));
        c.add(new Caso("KPI 4 occupazione", "KPI 4: fasce utilizzate per tipo di spazio, ultimi 12 mesi",
                "SELECT s.tipo, COUNT(*) FROM prenotazione p JOIN risorsa r ON r.id = p.risorsa_id JOIN spazio s ON s.id = r.spazio_id WHERE p.stato = 'UTILIZZATA' "
                        + "AND p.inizio_fascia >= " + DA + " AND p.inizio_fascia < DATE_ADD(" + OGGI + ", INTERVAL 1 DAY) AND p.inizio_fascia <= NOW() GROUP BY s.tipo",
                null, "indice tolto (DROP INDEX)", "ix_prenotazione_stato_fascia",
                "ALTER TABLE prenotazione DROP INDEX ix_prenotazione_stato_fascia", "ALTER TABLE prenotazione ADD KEY ix_prenotazione_stato_fascia (stato, inizio_fascia, utente_id)"));
        c.add(new Caso("KPI 5 mancata presentazione", "KPI 5: prenotazioni concluse (mancate e utilizzate), ultimi 12 mesi",
                "SELECT COALESCE(SUM(stato = 'MANCATA_PRESENTAZIONE'), 0), COALESCE(SUM(stato = 'UTILIZZATA'), 0) FROM prenotazione WHERE stato IN ('UTILIZZATA', 'MANCATA_PRESENTAZIONE') "
                        + "AND inizio_fascia >= " + DA + " AND inizio_fascia < DATE_ADD(" + OGGI + ", INTERVAL 1 DAY)",
                null, "indice tolto (DROP INDEX)", "ix_prenotazione_stato_fascia",
                "ALTER TABLE prenotazione DROP INDEX ix_prenotazione_stato_fascia", "ALTER TABLE prenotazione ADD KEY ix_prenotazione_stato_fascia (stato, inizio_fascia, utente_id)"));
        c.add(new Caso("KPI 6 titoli piu prestati", "KPI 6: i dieci titoli piu prestati, ultimi 12 mesi",
                "SELECT t.id, t.titolo, COUNT(*) AS prestiti FROM prestito p JOIN copia c ON c.id = p.copia_id JOIN titolo t ON t.id = c.titolo_id WHERE p.data_inizio BETWEEN "
                        + DA + " AND " + OGGI + " GROUP BY t.id, t.titolo ORDER BY prestiti DESC, t.titolo, t.id LIMIT 10",
                null, "indice tolto (DROP INDEX)", "ix_prestito_inizio",
                "ALTER TABLE prestito DROP INDEX ix_prestito_inizio", "ALTER TABLE prestito ADD KEY ix_prestito_inizio (data_inizio, utente_id, copia_id)"));
        c.add(new Caso("KPI 7 nuove iscrizioni", "KPI 7: prime attivazioni per mese, ultimi 12 mesi",
                "SELECT DATE_FORMAT(data_prima_attivazione, '%Y-%m') AS mese, COUNT(*) AS n FROM tessera WHERE data_prima_attivazione BETWEEN " + DA + " AND " + OGGI + " GROUP BY mese ORDER BY mese",
                null, "indice tolto (DROP INDEX)", "ix_tessera_prima_attivazione",
                "ALTER TABLE tessera DROP INDEX ix_tessera_prima_attivazione", "ALTER TABLE tessera ADD KEY ix_tessera_prima_attivazione (data_prima_attivazione)"));
        // stessi KPI su un periodo breve: con 12 mesi l'indice per data non e' selettivo (quasi tutti i prestiti ricadono nel periodo)
        String unMese = "DATE_SUB(CURDATE(), INTERVAL 1 MONTH)";
        c.add(new Caso("KPI 2 prestiti per mese, ultimo mese", "KPI 2 su un periodo breve: ultimo mese",
                "SELECT DATE_FORMAT(data_inizio, '%Y-%m') AS mese, COUNT(*) AS n FROM prestito WHERE data_inizio BETWEEN " + unMese + " AND " + OGGI + " GROUP BY mese ORDER BY mese",
                null, "indice tolto (DROP INDEX)", "ix_prestito_inizio",
                "ALTER TABLE prestito DROP INDEX ix_prestito_inizio", "ALTER TABLE prestito ADD KEY ix_prestito_inizio (data_inizio, utente_id, copia_id)"));
        c.add(new Caso("KPI 6 titoli piu prestati, ultimo mese", "KPI 6 su un periodo breve: ultimo mese",
                "SELECT t.id, t.titolo, COUNT(*) AS prestiti FROM prestito p JOIN copia c ON c.id = p.copia_id JOIN titolo t ON t.id = c.titolo_id WHERE p.data_inizio BETWEEN "
                        + unMese + " AND " + OGGI + " GROUP BY t.id, t.titolo ORDER BY prestiti DESC, t.titolo, t.id LIMIT 10",
                null, "indice tolto (DROP INDEX)", "ix_prestito_inizio",
                "ALTER TABLE prestito DROP INDEX ix_prestito_inizio", "ALTER TABLE prestito ADD KEY ix_prestito_inizio (data_inizio, utente_id, copia_id)"));
        c.add(new Caso("KPI 5 mancata presentazione, ultimo mese", "KPI 5 su un periodo breve: ultimo mese",
                "SELECT COALESCE(SUM(stato = 'MANCATA_PRESENTAZIONE'), 0), COALESCE(SUM(stato = 'UTILIZZATA'), 0) FROM prenotazione WHERE stato IN ('UTILIZZATA', 'MANCATA_PRESENTAZIONE') "
                        + "AND inizio_fascia >= " + unMese + " AND inizio_fascia < DATE_ADD(" + OGGI + ", INTERVAL 1 DAY)",
                null, "indice tolto (DROP INDEX)", "ix_prenotazione_stato_fascia",
                "ALTER TABLE prenotazione DROP INDEX ix_prenotazione_stato_fascia", "ALTER TABLE prenotazione ADD KEY ix_prenotazione_stato_fascia (stato, inizio_fascia, utente_id)"));
        return c;
    }

    // ------------------------------------------------------------------ mysql

    static List<String> sql(String script) throws Exception {
        Path f = Files.createTempFile("misura-", ".sql");
        Files.writeString(f, script, StandardCharsets.UTF_8);
        try {
            ProcessBuilder pb = new ProcessBuilder("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe", "-u", utente, "-N", "-B",
                    "--default-character-set=utf8mb4", schema);
            pb.environment().put("MYSQL_PWD", System.getenv("BIBLIOTECA_DB_PASSWORD"));
            pb.redirectInput(f.toFile());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int codice = p.waitFor();
            if (codice != 0) {
                throw new IllegalStateException("mysql ha risposto con errore: " + out.lines().filter(l -> l.contains("ERROR")).findFirst().orElse(out));
            }
            return out.lines().toList();
        } finally {
            Files.deleteIfExists(f);
        }
    }

    static String cronometro(String query, int riscald, int rip) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < riscald; i++) {
            b.append("SELECT COUNT(*) INTO @n FROM (").append(query).append(") q;\n");
        }
        for (int i = 0; i < rip; i++) {
            b.append("SET @t0 = SYSDATE(6);\nSELECT COUNT(*) INTO @n FROM (").append(query).append(") q;\nSELECT 'T', TIMESTAMPDIFF(MICROSECOND, @t0, SYSDATE(6));\n");
        }
        b.append("SELECT 'N', @n;\n");
        return b.toString();
    }

    record Misura(List<Long> microsecondi, String righe) {
    }

    static Misura misura(String query) throws Exception {
        long prima = Long.parseLong(sql(cronometro(query, 1, 1)).stream().filter(l -> l.startsWith("T")).findFirst().get().split("\t")[1]);
        int rip = prima > 1_000_000 ? Math.min(ripetizioni, 5) : ripetizioni;
        int risc = prima > 1_000_000 ? 0 : riscaldamento;
        List<Long> us = new ArrayList<>();
        String righe = "";
        for (String l : sql(cronometro(query, risc, rip))) {
            String[] c = l.split("\t");
            if (c[0].equals("T")) {
                us.add(Long.parseLong(c[1]));
            } else if (c[0].equals("N")) {
                righe = c[1];
            }
        }
        return new Misura(us, righe);
    }

    static double mediana(List<Long> v) {
        List<Long> s = new ArrayList<>(v);
        Collections.sort(s);
        int n = s.size();
        return n % 2 == 1 ? s.get(n / 2) / 1000.0 : (s.get(n / 2 - 1) + s.get(n / 2)) / 2000.0;
    }

    static double p95(List<Long> v) {
        List<Long> s = new ArrayList<>(v);
        Collections.sort(s);
        return s.get((int) Math.ceil(0.95 * s.size()) - 1) / 1000.0;
    }

    static String spiega(String query) throws Exception {
        // il client in modalita' batch scrive «\n» e «\t» come due caratteri: si riportano a capo e tabulazione veri
        return String.join("\n", sql("EXPLAIN ANALYZE " + query + ";\n")).replace("\\n", "\n").replace("\\t", "\t");
    }

    static void controllaIndici(List<Caso> casi, boolean ripara) throws Exception {
        for (Caso c : casi) {
            if (c.drop() == null) {
                continue;
            }
            String tabella = c.drop().split(" ")[2];
            String presente = sql("SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = '" + tabella
                    + "' AND index_name = '" + c.indice() + "';\n").get(0);
            if (presente.equals("0")) {
                System.out.println("ATTENZIONE: manca l'indice " + c.indice() + (ripara ? ": lo rimetto" : ""));
                if (ripara) {
                    sql(c.ripristina() + ";\n");
                }
            }
        }
    }

    // ------------------------------------------------------------------ main

    public static void main(String[] a) throws Exception {
        utente = System.getenv().getOrDefault("BIBLIOTECA_DB_UTENTE", "biblioteca_user");
        String url = String.valueOf(System.getenv("BIBLIOTECA_TEST_DB_URL"));
        if (!url.endsWith("_test")) {
            throw new IllegalStateException("BIBLIOTECA_TEST_DB_URL deve puntare a uno schema che finisce con _test");
        }
        schema = url.substring(url.lastIndexOf('/') + 1);
        uscita = Path.of(a.length > 0 ? a[0] : "docs/03-test/misure");
        if (a.length > 1) {
            ripetizioni = Integer.parseInt(a[1]);
        }
        if (a.length > 2) {
            riscaldamento = Integer.parseInt(a[2]);
        }
        Files.createDirectories(uscita);
        String titoli = sql("SELECT COUNT(*) FROM titolo;\n").get(0);
        if (!titoli.equals("18000")) {
            throw new IllegalStateException("servono i dati sintetici (18.000 titoli): trovati " + titoli);
        }

        System.out.println("# Ambiente");
        for (String l : sql("SELECT CONCAT('MySQL ', @@version, '; innodb_buffer_pool_size=', @@innodb_buffer_pool_size / 1048576, ' MB; innodb_page_size=', @@innodb_page_size, "
                + "'; innodb_flush_log_at_trx_commit=', @@innodb_flush_log_at_trx_commit, '; innodb_old_blocks_time=', @@innodb_old_blocks_time, '; schema=', DATABASE());\n")) {
            System.out.println(l);
        }

        List<Caso> casi = casi();
        controllaIndici(casi, true);
        indici(casi);
        controllaIndici(casi, false);
        memorizzazione();
        controllaIndici(casi, false);
    }

    // ------------------------------------------------------------------ (a) indici

    static void indici(List<Caso> casi) throws Exception {
        StringBuilder grezzi = new StringBuilder("caso;variante;ripetizione;microsecondi\n");
        StringBuilder riepilogo = new StringBuilder("caso;variante;righe;ripetizioni;mediana_ms;p95_ms;come\n");
        StringBuilder spiegazioni = new StringBuilder();
        System.out.println("\n# (a) Indici: mediana e p95 in millisecondi (" + ripetizioni + " ripetizioni dopo " + riscaldamento + " di riscaldamento)");
        System.out.printf("%-30s %-8s %10s %10s %8s%n", "caso", "variante", "mediana", "p95", "righe");
        for (Caso c : casi) {
            Misura con = misura(c.sqlCon());
            registra(grezzi, riepilogo, c, "con", con, c.indice().equals("—") ? "forma con tabella derivata" : "con l'indice " + c.indice());
            spiegazioni.append("=== ").append(c.nome()).append(" — CON (").append(c.domanda()).append(")\n").append(c.sqlCon()).append("\n")
                    .append(spiega(c.sqlCon())).append("\n\n");
            Misura senza;
            String sqlSenza = c.sqlSenza() != null ? c.sqlSenza() : c.sqlCon();
            if (c.drop() != null) {
                try {
                    sql(c.drop() + ";\n");
                    senza = misura(sqlSenza);
                    spiegazioni.append("=== ").append(c.nome()).append(" — SENZA (").append(c.comeSenza()).append(")\n").append(sqlSenza).append("\n")
                            .append(spiega(sqlSenza)).append("\n\n");
                } finally {
                    sql(c.ripristina() + ";\n");
                }
            } else {
                senza = misura(sqlSenza);
                spiegazioni.append("=== ").append(c.nome()).append(" — SENZA (").append(c.comeSenza()).append(")\n").append(sqlSenza).append("\n")
                        .append(spiega(sqlSenza)).append("\n\n");
            }
            registra(grezzi, riepilogo, c, "senza", senza, c.comeSenza());
            System.out.printf("%-30s %-8s %10.3f %10.3f %8s%n", c.nome(), "con", mediana(con.microsecondi()), p95(con.microsecondi()), con.righe());
            System.out.printf("%-30s %-8s %10.3f %10.3f %8s%n", "", "senza", mediana(senza.microsecondi()), p95(senza.microsecondi()), senza.righe());
        }
        Files.writeString(uscita.resolve("indici-grezzi.csv"), grezzi.toString(), StandardCharsets.UTF_8);
        Files.writeString(uscita.resolve("indici-riepilogo.csv"), riepilogo.toString(), StandardCharsets.UTF_8);
        Files.writeString(uscita.resolve("indici-explain.txt"), spiegazioni.toString(), StandardCharsets.UTF_8);
    }

    static void registra(StringBuilder grezzi, StringBuilder riepilogo, Caso c, String variante, Misura m, String come) {
        for (int i = 0; i < m.microsecondi().size(); i++) {
            grezzi.append(c.nome()).append(';').append(variante).append(';').append(i + 1).append(';').append(m.microsecondi().get(i)).append('\n');
        }
        riepilogo.append(c.nome()).append(';').append(variante).append(';').append(m.righe()).append(';').append(m.microsecondi().size()).append(';')
                .append(String.format("%.3f", mediana(m.microsecondi())).replace('.', ',')).append(';')
                .append(String.format("%.3f", p95(m.microsecondi())).replace('.', ',')).append(';').append(come).append('\n');
    }

    // ------------------------------------------------------------------ (b) memorizzazione

    static long contatore(String nome) throws Exception {
        return Long.parseLong(sql("SHOW GLOBAL STATUS LIKE '" + nome + "';\n").get(0).split("\t")[1]);
    }

    static void memorizzazione() throws Exception {
        System.out.println("\n# (b) Memorizzazione");
        StringBuilder tab = new StringBuilder("tabella;righe_stimate;dati_kb;indici_kb;totale_kb\n");
        long totDati = 0;
        long totIdx = 0;
        for (String l : sql("SELECT table_name, table_rows, ROUND(data_length / 1024), ROUND(index_length / 1024) FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() AND table_name <> 'riempimento_misura' ORDER BY data_length + index_length DESC;\n")) {
            String[] c = l.split("\t");
            long d = Long.parseLong(c[2]);
            long i = Long.parseLong(c[3]);
            totDati += d;
            totIdx += i;
            tab.append(c[0]).append(';').append(c[1]).append(';').append(d).append(';').append(i).append(';').append(d + i).append('\n');
            System.out.printf("%-20s righe~%8s  dati %8d KB  indici %8d KB%n", c[0], c[1], d, i);
        }
        tab.append("TOTALE;;").append(totDati).append(';').append(totIdx).append(';').append(totDati + totIdx).append('\n');
        System.out.printf("%-20s %20s dati %8d KB  indici %8d KB (indici/dati = %.2f)%n", "TOTALE", "", totDati, totIdx, (double) totIdx / totDati);
        Files.writeString(uscita.resolve("memorizzazione-tabelle.csv"), tab.toString(), StandardCharsets.UTF_8);

        // cache fredda: si riempie il buffer pool con una tabella grande (tre scansioni a piu' di un secondo l'una dall'altra, oltre
        // innodb_old_blocks_time, cosi' le sue pagine passano nella parte "giovane" della lista LRU e cacciano quelle del catalogo)
        StringBuilder bp = new StringBuilder("ricerca;fase;letture_logiche;letture_da_disco;tempo_ms\n");
        String[][] ricerche = {
                { "titolo per parole", "SELECT t.id FROM titolo t WHERE MATCH(t.titolo) AGAINST ('+giardino* +mare*' IN BOOLEAN MODE) ORDER BY t.titolo, t.id LIMIT 20" },
                { "autore per cognome", casi().get(1).sqlCon() },
                { "KPI 2 prestiti per mese", casi().get(7).sqlCon() } };
        try {
            sql("DROP TABLE IF EXISTS riempimento_misura;\nCREATE TABLE riempimento_misura (id INT AUTO_INCREMENT PRIMARY KEY, d VARCHAR(250) NOT NULL) ENGINE=InnoDB;\n"
                    + "INSERT INTO riempimento_misura (d) SELECT REPEAT('x', 240) FROM copia a JOIN copia b ON b.id <= 36 WHERE a.id <= 25000;\n");
            long mb = Long.parseLong(sql("SELECT ROUND((data_length + index_length) / 1048576) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'riempimento_misura';\n").get(0));
            System.out.println("Tabella di riempimento: " + mb + " MB (buffer pool: " + sql("SELECT @@innodb_buffer_pool_size / 1048576;\n").get(0) + " MB)");
            for (String[] r : ricerche) {
                // riscaldamento: il catalogo sta nella cache
                sql(cronometro(r[1], 3, 0));
                for (int i = 0; i < 3; i++) {
                    sql("SELECT COUNT(*), SUM(LENGTH(d)) FROM riempimento_misura;\nDO SLEEP(1.2);\n");
                }
                long l0 = contatore("Innodb_buffer_pool_read_requests");
                long d0 = contatore("Innodb_buffer_pool_reads");
                double fredda = primoTempo(r[1]);
                long l1 = contatore("Innodb_buffer_pool_read_requests");
                long d1 = contatore("Innodb_buffer_pool_reads");
                bp.append(r[0]).append(";fredda;").append(l1 - l0).append(';').append(d1 - d0).append(';').append(String.format("%.3f", fredda).replace('.', ',')).append('\n');
                List<Long> calda = new ArrayList<>();
                long l2 = contatore("Innodb_buffer_pool_read_requests");
                long d2 = contatore("Innodb_buffer_pool_reads");
                for (String l : sql(cronometro(r[1], 0, 10))) {
                    String[] c = l.split("\t");
                    if (c[0].equals("T")) {
                        calda.add(Long.parseLong(c[1]));
                    }
                }
                long l3 = contatore("Innodb_buffer_pool_read_requests");
                long d3 = contatore("Innodb_buffer_pool_reads");
                bp.append(r[0]).append(";calda (10 esecuzioni);").append(l3 - l2).append(';').append(d3 - d2).append(';').append(String.format("%.3f", mediana(calda)).replace('.', ',')).append('\n');
                System.out.printf("%-26s fredda: %8d letture logiche, %6d da disco, %9.3f ms | calda (10 esecuzioni): %9d letture logiche, %3d da disco, mediana %8.3f ms%n",
                        r[0], l1 - l0, d1 - d0, fredda, l3 - l2, d3 - d2, mediana(calda));
            }
        } finally {
            sql("DROP TABLE IF EXISTS riempimento_misura;\n");
        }
        Files.writeString(uscita.resolve("memorizzazione-buffer-pool.csv"), bp.toString(), StandardCharsets.UTF_8);
    }

    static double primoTempo(String query) throws Exception {
        for (String l : sql(cronometro(query, 0, 1))) {
            if (l.startsWith("T")) {
                return Long.parseLong(l.split("\t")[1]) / 1000.0;
            }
        }
        throw new IOException("nessun tempo");
    }
}
