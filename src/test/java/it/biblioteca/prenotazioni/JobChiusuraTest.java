package it.biblioteca.prenotazioni;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.support.CronExpression;

import it.biblioteca.prenotazioni.service.ChiusuraPrenotazioniJob;
import it.biblioteca.prenotazioni.service.PrenotazioneService;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * UC-11, SD-5, RB-19, V-11: il job chiude le confermate la cui fascia e' cominciata da almeno 16 minuti; usa solo il Clock
 * iniettato, e' idempotente (una transazione breve per riga, C-11) e nei test non parte da solo.
 */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class JobChiusuraTest {

    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private ClockDiProva clock;
    @Autowired
    private ChiusuraPrenotazioniJob job;
    @Autowired
    private ApplicationContext contesto;

    private LocalDate giorno;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
        giorno = LocalDate.now(ZoneId.of("Europe/Rome")).plusDays(2);
        while (giorno.getDayOfWeek() == DayOfWeek.SUNDAY) {
            giorno = giorno.plusDays(1);
        }
        jdbc.update("DELETE FROM prenotazione");
    }

    private int inserisci(String cognome, String codice, LocalDateTime inizio, String stato) {
        String annullata = stato.equals("ANNULLATA") ? "NOW()" : "NULL";
        String checkIn = stato.equals("UTILIZZATA") ? "NOW()" : "NULL";
        jdbc.update("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il, check_in_il) "
                + "SELECT u.id, r.id, ?, ?, NOW(), " + annullata + ", " + checkIn + " FROM utente u, risorsa r "
                + "WHERE u.cognome = ? AND r.codice = ?", inizio, stato, cognome, codice);
        return jdbc.queryForObject("SELECT MAX(id) FROM prenotazione", Integer.class);
    }

    private String stato(int id) {
        return jdbc.queryForObject("SELECT stato FROM prenotazione WHERE id = ?", String.class, id);
    }

    @Test
    void nonPartePrimaDiHhQuindiciCinquantanoveEChiudeDaHhSedici() {
        int id = inserisci("Ferrari", "L20", giorno.atTime(10, 0), "CONFERMATA");
        clock.fissa(giorno.atTime(10, 15, 59));
        job.esegui();
        assertThat(stato(id)).as("hh:15:59: ancora valida per il check-in").isEqualTo("CONFERMATA");
        clock.fissa(giorno.atTime(10, 16, 0));
        job.esegui();
        assertThat(stato(id)).as("hh:16:00: mancata presentazione").isEqualTo("MANCATA_PRESENTAZIONE");
        assertThat(jdbc.queryForObject("SELECT check_in_il IS NULL AND annullata_il IS NULL FROM prenotazione WHERE id = ?", Boolean.class, id))
                .isTrue();
    }

    @Test
    void chiudeSoloLeConfermateScaduteEnonToccaLeAltre() {
        int scaduta1 = inserisci("Ferrari", "L20", giorno.atTime(9, 0), "CONFERMATA");
        int scaduta2 = inserisci("Costa", "L21", giorno.atTime(10, 0), "CONFERMATA");
        int incorso = inserisci("Fontana", "L22", giorno.atTime(11, 0), "CONFERMATA");
        int futura = inserisci("Mancini", "L23", giorno.atTime(12, 0), "CONFERMATA");
        int usata = inserisci("Colombo", "L24", giorno.atTime(9, 0), "UTILIZZATA");
        int annullata = inserisci("Esposito", "L25", giorno.atTime(9, 0), "ANNULLATA");
        clock.fissa(giorno.atTime(11, 5));
        job.esegui();
        assertThat(stato(scaduta1)).isEqualTo("MANCATA_PRESENTAZIONE");
        assertThat(stato(scaduta2)).isEqualTo("MANCATA_PRESENTAZIONE");
        assertThat(stato(incorso)).as("la fascia delle 11:00 e' in corso, check-in ancora aperto").isEqualTo("CONFERMATA");
        assertThat(stato(futura)).isEqualTo("CONFERMATA");
        assertThat(stato(usata)).isEqualTo("UTILIZZATA");
        assertThat(stato(annullata)).isEqualTo("ANNULLATA");
    }

    @Test
    void ilSecondoGiroNonFaNullaERiprendeLeRigheArrivateDopo() {
        int a = inserisci("Ferrari", "L20", giorno.atTime(9, 0), "CONFERMATA");
        clock.fissa(giorno.atTime(9, 20));
        job.esegui();
        assertThat(stato(a)).isEqualTo("MANCATA_PRESENTAZIONE");
        LocalDateTime modifica = jdbc.queryForObject("SELECT COALESCE(MAX(creata_il), NOW()) FROM prenotazione", LocalDateTime.class);
        job.esegui();
        job.esegui();
        assertThat(stato(a)).isEqualTo("MANCATA_PRESENTAZIONE");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM prenotazione", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT MAX(creata_il) FROM prenotazione", LocalDateTime.class)).isEqualTo(modifica);
        // un'altra prenotazione scaduta, comparsa dopo, si chiude al giro seguente (il criterio dipende dall'orologio, non dal giro prima)
        int b = inserisci("Costa", "L21", giorno.atTime(9, 0), "CONFERMATA");
        job.esegui();
        assertThat(stato(b)).isEqualTo("MANCATA_PRESENTAZIONE");
    }

    @Test
    void ilCriterioUsaLOrologioNonLOraDelSistema() {
        // la fascia e' fra due giorni: con l'ora vera sarebbe lontana, con l'orologio fissato dopo l'inizio e' scaduta
        int id = inserisci("Ferrari", "L20", giorno.atTime(15, 0), "CONFERMATA");
        clock.fissa(giorno.atTime(14, 59));
        job.esegui();
        assertThat(stato(id)).isEqualTo("CONFERMATA");
        clock.fissa(giorno.plusDays(1).atTime(0, 0));
        job.esegui();
        assertThat(stato(id)).isEqualTo("MANCATA_PRESENTAZIONE");
    }

    @Test
    void unErroreNonFermaIlJobEIlGiroDopoRiprova() {
        PrenotazioneService servizio = mock(PrenotazioneService.class);
        when(servizio.chiudiScadute()).thenThrow(new IllegalStateException("database non raggiungibile")).thenReturn(3);
        ChiusuraPrenotazioniJob fittizio = new ChiusuraPrenotazioniJob(servizio);
        fittizio.esegui();      // l'errore e' registrato, non si propaga
        fittizio.esegui();
        verify(servizio, times(2)).chiudiScadute();
    }

    @Test
    void ilJobGiraOgniMinutoAlSecondoZeroOraDiRoma() throws Exception {
        Method esegui = ChiusuraPrenotazioniJob.class.getMethod("esegui");
        Scheduled s = esegui.getAnnotation(Scheduled.class);
        assertThat(s).isNotNull();
        assertThat(s.cron()).isEqualTo("0 * * * * *");
        assertThat(s.zone()).isEqualTo("Europe/Rome");
        CronExpression cron = CronExpression.parse(s.cron());
        ZonedDateTime x = ZonedDateTime.of(2026, 11, 3, 10, 15, 30, 0, ZoneId.of("Europe/Rome"));
        assertThat(cron.next(x)).isEqualTo(x.withSecond(0).plusMinutes(1));
        assertThat(cron.next(x.withSecond(0))).isEqualTo(x.withSecond(0).plusMinutes(1));
    }

    @Test
    void neiTestLaPianificazioneEDisattivata() {
        assertThat(contesto.getBeanNamesForType(ScheduledAnnotationBeanPostProcessor.class))
                .as("nessun pianificatore: il job si invoca solo a mano").isEmpty();
        assertThat(contesto.getBean(ChiusuraPrenotazioniJob.class)).isNotNull();
    }
}
