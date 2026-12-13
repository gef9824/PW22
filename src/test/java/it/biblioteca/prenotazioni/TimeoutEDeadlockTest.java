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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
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
 * Timeout di attesa di un blocco (MySQL 1205) e deadlock (1213): entrambi arrivano come {@code PessimisticLockingFailureException} e
 * diventano 409 {@code CONFLITTO_DI_CONCORRENZA} senza dettagli (nessun nuovo tentativo automatico). L'attesa dei blocchi è di 5 secondi
 * per ogni connessione del pool ({@code connection-init-sql} di Hikari, predefinito MySQL 50 s). La transazione è annullata per intero:
 * la stessa richiesta riprovata dopo il rilascio riesce.
 */
@DatabaseDiTest
@AutoConfigureMockMvc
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
    @DisplayName("Una risorsa bloccata da un altro dà 409 dopo cinque secondi e la richiesta riprovata riesce")
    void risorsaBloccataDa409DopoCinqueSecondi() throws Exception {
        int l20 = risorsa("L20");
        ClienteHttp ferrari = AccessiDiProva.come(mvc, jdbc, servizioToken, "Ferrari");
        try (Connection occupante = dataSource.getConnection()) {
            occupante.setAutoCommit(false);
            try (Statement s = occupante.createStatement()) {
                s.execute("SELECT id FROM risorsa WHERE id = " + l20 + " FOR UPDATE");
            }
            long inizio = System.nanoTime();
            MvcResult r = ferrari.post("/api/v1/prenotazioni",
                    "{\"risorsaId\":" + l20 + ",\"inizioFascia\":\"" + giorno.atTime(10, 0) + ":00\"}");
            long secondi = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - inizio);
            occupante.rollback();

            assertThat(secondi).as("attesa di circa 5 s (innodb_lock_wait_timeout della connessione), non 50").isBetween(4L, 15L);
            assertThat(stato(r)).as(corpo(r)).isEqualTo(409);
            assertThat(campo(r, "$.codice")).isEqualTo("CONFLITTO_DI_CONCORRENZA");
            assertThat(campo(r, "$.messaggio")).contains("riprova");
            assertThat(corpo(r)).as("nessun dettaglio interno").doesNotContain("Lock wait").doesNotContain("Exception")
                    .doesNotContain("risorsa").doesNotContain("SELECT");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione", Integer.class)).as("transazione annullata").isZero();
        }
        // dopo il rilascio la stessa richiesta riesce: il timeout non lascia nulla a metà
        MvcResult riuscita = ferrari.post("/api/v1/prenotazioni",
                "{\"risorsaId\":" + l20 + ",\"inizioFascia\":\"" + giorno.atTime(10, 0) + ":00\"}");
        assertThat(stato(riuscita)).as(corpo(riuscita)).isEqualTo(201);
        assertThat(campo(riuscita, "$.stato")).isEqualTo("CONFERMATA");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione", Integer.class)).isEqualTo(1);
    }

    @Test
    void ogniConnessioneDelPoolHaAttesaDiCinqueSecondi() throws Exception {
        // si prendono più connessioni insieme, così si controllano davvero quelle del pool e non una sola
        java.util.List<Connection> aperte = new java.util.ArrayList<>();
        try {
            for (int i = 0; i < 5; i++) {
                aperte.add(dataSource.getConnection());
            }
            for (Connection c : aperte) {
                try (Statement s = c.createStatement(); java.sql.ResultSet r = s.executeQuery("SELECT @@session.innodb_lock_wait_timeout")) {
                    r.next();
                    assertThat(r.getInt(1)).isEqualTo(5);
                }
            }
        } finally {
            for (Connection c : aperte) {
                c.close();
            }
        }
    }

    @Test
    void ilDeadlockDiventaLoStesso409SenzaDettagli() {
        for (org.springframework.dao.PessimisticLockingFailureException e : java.util.List.of(
                new org.springframework.dao.DeadlockLoserDataAccessException("Deadlock found (dettaglio interno)", null),
                new CannotAcquireLockException("Lock wait timeout (dettaglio interno)"))) {
            var richiesta = new org.springframework.mock.web.MockHttpServletRequest("POST", "/api/v1/prestiti");
            var r = new it.biblioteca.comune.controller.GestoreErrori(clock).conflittoDiConcorrenza(e, richiesta);
            assertThat(r.getStatusCode().value()).isEqualTo(409);
            assertThat(r.getBody().codice()).isEqualTo("CONFLITTO_DI_CONCORRENZA");
            assertThat(r.getBody().messaggio()).contains("riprova").doesNotContain("dettaglio interno");
            assertThat(r.getBody().campi()).isNull();
        }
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
