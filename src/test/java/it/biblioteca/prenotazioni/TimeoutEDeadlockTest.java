package it.biblioteca.prenotazioni;

import static it.biblioteca.test.Risposte.campo;
import static it.biblioteca.test.Risposte.corpo;
import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.comune.config.ConfigurazioneTempo;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.test.AccessiDiProva;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Evidenza per la proposta su timeout di blocco e deadlock (nessuna mappatura e' implementata): oggi un'attesa di
 * blocco scaduta (MySQL 1205) o un deadlock (1213) arrivano al gestore degli errori come eccezioni di accesso ai dati
 * non previste e la risposta e' un 500 senza codice dell'elenco di 2.4. Il test fissa il comportamento attuale e
 * mostra che i due casi sono riconoscibili dal tipo di eccezione, quindi mappabili senza cambiare il design.
 * L'attesa e' portata a 2 secondi con {@code connection-init-sql} solo in questa classe (predefinito MySQL: 50 s).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "spring.datasource.hikari.connection-init-sql=SET SESSION innodb_lock_wait_timeout=2")
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class TimeoutEDeadlockTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ClockDiProva clock;
    @Autowired
    private ServizioToken servizioToken;

    private LocalDate giorno;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        jdbc.update("DELETE FROM prenotazione");
        LocalDate d = LocalDate.now(ConfigurazioneTempo.FUSO).plusDays(2);
        while (d.getDayOfWeek() == DayOfWeek.SUNDAY) {
            d = d.plusDays(1);
        }
        giorno = d;
        clock.fissa(giorno.minusDays(1).atTime(8, 0));
    }

    private int risorsa(String codice) {
        return jdbc.queryForObject("SELECT id FROM risorsa WHERE codice = ?", Integer.class, codice);
    }

    @Test
    void unaRisorsaBloccataDaUnAltroPortaAlTimeoutEOggiLaRispostaE500SenzaCodice() throws Exception {
        int l20 = risorsa("L20");
        ClienteHttp ferrari = AccessiDiProva.come(mvc, jdbc, servizioToken, "Ferrari");
        try (Connection occupante = dataSource.getConnection()) {
            occupante.setAutoCommit(false);
            try (Statement s = occupante.createStatement()) {
                s.execute("SELECT id FROM risorsa WHERE id = " + l20 + " FOR UPDATE");
            }
            long inizio = System.nanoTime();
            Throwable lanciata = catchThrowable(() -> ferrari.post("/api/v1/prenotazioni",
                    "{\"risorsaId\":" + l20 + ",\"inizioFascia\":\"" + giorno.atTime(10, 0) + ":00\"}"));
            long secondi = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - inizio);
            occupante.rollback();

            assertThat(secondi).as("attesa del blocco, poi errore").isBetween(1L, 10L);
            // nessun gestore la mappa: MockMvc rilancia l'eccezione, in esecuzione reale il contenitore risponde 500 senza codice di 2.4
            assertThat(lanciata).as("oggi il timeout non e' mappato in un errore di 2.4").isNotNull();
            Throwable causa = lanciata;
            while (causa != null && !(causa instanceof PessimisticLockingFailureException)) {
                causa = causa.getCause();
            }
            assertThat(causa).as("famiglia riconoscibile: CannotAcquireLockException e' un PessimisticLockingFailureException")
                    .isInstanceOf(CannotAcquireLockException.class);
            Throwable sql = causa;
            while (sql != null && !(sql instanceof SQLException)) {
                sql = sql.getCause();
            }
            assertThat(sql).isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getErrorCode()).as("MySQL 1205").isEqualTo(1205));
        }
        // dopo il rilascio la stessa richiesta riesce: il timeout non lascia nulla a meta'
        MvcResult riuscita = ferrari.post("/api/v1/prenotazioni",
                "{\"risorsaId\":" + l20 + ",\"inizioFascia\":\"" + giorno.atTime(10, 0) + ":00\"}");
        assertThat(stato(riuscita)).as(corpo(riuscita)).isEqualTo(201);
        assertThat(campo(riuscita, "$.stato")).isEqualTo("CONFERMATA");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione", Integer.class)).isEqualTo(1);
    }

    @Test
    void unDeadlockRealeDaErrore1213ConStatoSql40001() throws Exception {
        int a = risorsa("L21");
        int b = risorsa("L22");
        CountDownLatch primoBloccoPreso = new CountDownLatch(2);
        CompletableFuture<Integer> uno = CompletableFuture.supplyAsync(() -> bloccaInOrdine(a, b, primoBloccoPreso));
        CompletableFuture<Integer> due = CompletableFuture.supplyAsync(() -> bloccaInOrdine(b, a, primoBloccoPreso));
        int esito1 = uno.get(30, TimeUnit.SECONDS);
        int esito2 = due.get(30, TimeUnit.SECONDS);
        assertThat(java.util.List.of(esito1, esito2)).as("una transazione e' scelta come vittima (1213), l'altra completa")
                .containsExactlyInAnyOrder(0, 1213);
    }

    /** 0 se completa; altrimenti il codice d'errore MySQL. Prende i due blocchi in ordine opposto fra i due thread. */
    private int bloccaInOrdine(int primo, int secondo, CountDownLatch partenza) {
        try (Connection c = dataSource.getConnection()) {
            c.setAutoCommit(false);
            try (Statement s = c.createStatement()) {
                s.execute("SELECT id FROM risorsa WHERE id = " + primo + " FOR UPDATE");
                partenza.countDown();
                partenza.await(10, TimeUnit.SECONDS);
                s.execute("SELECT id FROM risorsa WHERE id = " + secondo + " FOR UPDATE");
                c.commit();
                return 0;
            } catch (SQLException e) {
                assertThat(e.getSQLState()).isEqualTo("40001");
                c.rollback();
                return e.getErrorCode();
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
