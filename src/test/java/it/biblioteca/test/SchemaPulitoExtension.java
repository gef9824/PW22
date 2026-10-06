package it.biblioteca.test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * Prima di ogni prova riporta il database di test allo stato dello schema appena creato: tabelle vuote tranne i dati di
 * riferimento (4 ruoli, 3 spazi). Di norma svuota le tabelle (veloce); se il database non ha lo schema, o i dati di
 * riferimento sono stati alterati, lo ricrea dallo script. Il nome del database e' gia' controllato (_test).
 */
public class SchemaPulitoExtension implements BeforeEachCallback {

    private static final List<String> TABELLE_DATI = List.of("prenotazione", "risorsa", "prestito", "copia",
            "titolo_autore", "titolo", "autore", "genere", "tessera", "utente_ruolo", "utente");

    @Override
    public void beforeEach(ExtensionContext contesto) throws Exception {
        var applicazione = SpringExtension.getApplicationContext(contesto);
        applicazione.getBean(ClockDiProva.class).ripristina();
        DataSource dataSource = applicazione.getBean(DataSource.class);
        if (!svuota(dataSource)) {
            ScriptSql.ricreaSchema(dataSource);
        }
    }

    /** Svuota le tabelle dati. Restituisce false se serve ricreare lo schema. */
    private boolean svuota(DataSource dataSource) throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            DatabaseDiTest.Protezione.verificaUrl("jdbc:mysql://host/" + c.getCatalog());
            try {
                s.execute("SET FOREIGN_KEY_CHECKS = 0");
                for (String tabella : TABELLE_DATI) {
                    s.execute("TRUNCATE TABLE " + tabella);
                }
            } catch (SQLException e) {
                return false; // schema mancante o incompleto
            } finally {
                s.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
            return datiDiRiferimentoIntatti(s);
        }
    }

    private boolean datiDiRiferimentoIntatti(Statement s) throws SQLException {
        try (ResultSet r = s.executeQuery("SELECT GROUP_CONCAT(nome ORDER BY id) FROM ruolo")) {
            if (!r.next() || !"UTENTE,OPERATORE,BIBLIOTECARIO,AMMINISTRATORE".equals(r.getString(1))) {
                return false;
            }
        }
        try (ResultSet r = s.executeQuery("SELECT GROUP_CONCAT(CONCAT(nome, ':', tipo) ORDER BY id SEPARATOR '|') FROM spazio")) {
            return r.next() && "Sala lettura:SALA_LETTURA|Sala studio:SALA_STUDIO|Sala per gruppi:SALA_GRUPPI"
                    .equals(r.getString(1));
        }
    }
}
