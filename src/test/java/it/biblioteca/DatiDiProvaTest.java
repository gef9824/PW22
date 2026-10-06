package it.biblioteca;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Prova gli script dei dati di prova (V-07) sul database di test: lo schema viene ricreato prima di ogni prova e
 * di nuovo alla fine, cosi' gli altri test trovano le tabelle vuote.
 */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class DatiDiProvaTest {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    @AfterEach
    void schemaVuoto() throws Exception {
        ScriptSql.ricreaSchema(dataSource);
    }

    private long conta(String sql) {
        return jdbc.queryForObject(sql, Long.class);
    }

    @Test
    void loSchemaContieneSoloIDatiDiRiferimento() {
        assertThat(conta("SELECT COUNT(*) FROM ruolo")).isEqualTo(4);
        assertThat(conta("SELECT COUNT(*) FROM spazio")).isEqualTo(3);
        assertThat(conta("SELECT COUNT(*) FROM utente")).isZero();
    }

    @Test
    void datiDimostrativi() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");

        assertThat(conta("SELECT COUNT(*) FROM utente")).isEqualTo(20);
        assertThat(conta("SELECT COUNT(*) FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id "
                + "WHERE r.nome = 'AMMINISTRATORE'")).isEqualTo(1);
        assertThat(conta("SELECT COUNT(*) FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id "
                + "WHERE r.nome = 'BIBLIOTECARIO'")).isEqualTo(5);
        assertThat(conta("SELECT COUNT(*) FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id "
                + "WHERE r.nome = 'OPERATORE'")).isEqualTo(2);
        assertThat(conta("SELECT COUNT(*) FROM tessera WHERE stato = 'IN_ATTESA'")).isEqualTo(2);
        assertThat(conta("SELECT COUNT(*) FROM tessera WHERE stato = 'ATTIVA' AND CURDATE() > data_scadenza"))
                .isEqualTo(2);
        assertThat(conta("SELECT COUNT(*) FROM tessera WHERE stato = 'ATTIVA' AND CURDATE() <= data_scadenza"))
                .isEqualTo(8);
        assertThat(conta("SELECT COUNT(*) FROM titolo")).isEqualTo(12);
        assertThat(conta("SELECT COUNT(*) FROM copia")).isEqualTo(27);
        assertThat(conta("SELECT COUNT(*) FROM copia WHERE ritirata")).isEqualTo(1);
        assertThat(conta("SELECT COUNT(*) FROM risorsa")).isEqualTo(61);

        // Casi limite per le prove manuali: 5 prestiti aperti, ritardo di 5 e di 20 giorni, 4 prenotazioni nello stesso giorno
        assertThat(conta("SELECT COUNT(*) FROM prestito p JOIN utente u ON u.id = p.utente_id "
                + "WHERE u.cognome = 'Romano' AND p.data_restituzione IS NULL")).isEqualTo(5);
        assertThat(conta("SELECT MAX(DATEDIFF(CURDATE(), p.data_scadenza)) FROM prestito p JOIN utente u ON u.id = p.utente_id "
                + "WHERE u.cognome = 'Colombo' AND p.data_restituzione IS NULL")).isEqualTo(5);
        assertThat(conta("SELECT MAX(DATEDIFF(CURDATE(), p.data_scadenza)) FROM prestito p JOIN utente u ON u.id = p.utente_id "
                + "WHERE u.cognome = 'Ricci' AND p.data_restituzione IS NULL")).isEqualTo(20);
        assertThat(conta("SELECT COUNT(*) FROM prenotazione pr JOIN utente u ON u.id = pr.utente_id "
                + "WHERE u.cognome = 'Mancini' AND pr.stato <> 'ANNULLATA'")).isEqualTo(4);
        assertThat(conta("SELECT COUNT(*) FROM prenotazione")).isEqualTo(18);
        assertThat(conta("SELECT COUNT(*) FROM prenotazione WHERE WEEKDAY(inizio_fascia) = 6")).isZero();
    }

    @Test
    void datiSintetici() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-sintetici");

        assertThat(conta("SELECT COUNT(*) FROM titolo")).isEqualTo(18_000);
        assertThat(conta("SELECT COUNT(*) FROM copia")).isEqualTo(25_000);
        assertThat(conta("SELECT COUNT(*) FROM utente WHERE codice_fiscale LIKE 'SINT0%'")).isEqualTo(3_500);
        assertThat(conta("SELECT COUNT(*) FROM prestito WHERE data_inizio > DATE_SUB(CURDATE(), INTERVAL 12 MONTH)"))
                .isEqualTo(14_000);
        assertThat(conta("SELECT COUNT(DISTINCT utente_id) FROM prestito "
                + "WHERE data_inizio > DATE_SUB(CURDATE(), INTERVAL 12 MONTH)")).isEqualTo(1_200);
        assertThat(conta("SELECT COUNT(*) FROM prenotazione")).isEqualTo(12_000);

        // Coerenza con le regole: nessun utente oltre 5 prestiti aperti, nessun prestito aperto su copia ritirata,
        // nessuna prenotazione confermata con il termine del check-in gia' passato
        assertThat(conta("SELECT COALESCE(MAX(c), 0) FROM (SELECT COUNT(*) c FROM prestito "
                + "WHERE data_restituzione IS NULL GROUP BY utente_id) x")).isLessThanOrEqualTo(5);
        assertThat(conta("SELECT COUNT(*) FROM prestito p JOIN copia c ON c.id = p.copia_id "
                + "WHERE p.data_restituzione IS NULL AND c.ritirata")).isZero();
        assertThat(conta("SELECT COUNT(*) FROM prenotazione WHERE stato = 'CONFERMATA' "
                + "AND TIMESTAMPADD(MINUTE, 16, inizio_fascia) <= NOW()")).isZero();
        assertThat(conta("SELECT COALESCE(MAX(c), 0) FROM (SELECT COUNT(*) c FROM prenotazione "
                + "WHERE stato <> 'ANNULLATA' GROUP BY utente_id, DATE(inizio_fascia)) x")).isLessThanOrEqualTo(4);
    }
}
