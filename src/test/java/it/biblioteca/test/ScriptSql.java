package it.biblioteca.test;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * Esegue gli script SQL di {@code src/main/resources/db} sul database dei test. Lo schema contiene
 * {@code USE biblioteca;}: la riga e' sostituita con il database della connessione, che per i test
 * finisce sempre con _test (vedi {@link DatabaseDiTest}).
 */
public final class ScriptSql {

    private ScriptSql() {
    }

    /** Cancella e ricrea tutte le tabelle (con i dati di riferimento: ruoli e spazi). */
    public static void ricreaSchema(DataSource dataSource) throws Exception {
        try (Connection connessione = dataSource.getConnection()) {
            String database = connessione.getCatalog();
            DatabaseDiTest.Protezione.verificaUrl("jdbc:mysql://host/" + database);
            String testo = new ClassPathResource("db/schema.sql").getContentAsString(StandardCharsets.UTF_8);
            if (!testo.contains("USE biblioteca;")) {
                throw new IllegalStateException("Nello schema manca la riga USE biblioteca;");
            }
            esegui(connessione, testo.replace("USE biblioteca;", "USE " + database + ";"));
        }
    }

    /** Esegue uno script di dati (nome senza estensione, ad esempio {@code dati-dimostrativi}) sullo schema attuale. */
    public static void caricaDati(DataSource dataSource, String nomeScript) throws Exception {
        try (Connection connessione = dataSource.getConnection()) {
            DatabaseDiTest.Protezione.verificaUrl("jdbc:mysql://host/" + connessione.getCatalog());
            String testo = new ClassPathResource("db/" + nomeScript + ".sql").getContentAsString(StandardCharsets.UTF_8);
            esegui(connessione, testo);
        }
    }

    private static void esegui(Connection connessione, String testo) throws SQLException {
        ScriptUtils.executeSqlScript(connessione,
                new EncodedResource(new ByteArrayResource(testo.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8));
    }
}
