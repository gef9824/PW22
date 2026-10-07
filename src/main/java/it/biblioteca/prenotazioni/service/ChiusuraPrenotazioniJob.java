package it.biblioteca.prenotazioni.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chiusura automatica delle prenotazioni senza check-in (UC-11, SD-5, D-09). Parte al secondo 0 di ogni minuto (ora di
 * {@code Europe/Rome}) e chiama solo {@link PrenotazioneService#chiudiScadute()}, che legge il {@code Clock} iniettato:
 * il job non ha regole proprie ne' un'ora propria. Se il database da' un errore lo registra e il minuto dopo riprova con
 * lo stesso criterio (dipende dall'orologio, non dall'esito del minuto precedente): nessuna prenotazione si perde.
 * Una sola istanza dell'applicazione (2.1, §2.1.8): non serve un blocco tra piu' job. Nei test la pianificazione e'
 * spenta ({@code biblioteca.pianificazione.attiva=false}) e il job si invoca a mano con {@link #esegui()}.
 */
@Component
public class ChiusuraPrenotazioniJob {

    /** Ogni minuto al secondo 0 (formato Spring: secondo, minuto, ora, giorno, mese, giorno della settimana). */
    public static final String CRON = "0 * * * * *";
    public static final String FUSO = "Europe/Rome";

    private static final Logger LOG = LoggerFactory.getLogger(ChiusuraPrenotazioniJob.class);

    private final PrenotazioneService servizio;

    public ChiusuraPrenotazioniJob(PrenotazioneService servizio) {
        this.servizio = servizio;
    }

    @Scheduled(cron = CRON, zone = FUSO)
    public void esegui() {
        try {
            int chiuse = servizio.chiudiScadute();
            if (chiuse > 0) {
                LOG.info("Chiuse {} prenotazioni senza check-in", chiuse);
            }
        } catch (RuntimeException e) {
            LOG.error("Chiusura delle prenotazioni non riuscita: si riprova al minuto successivo", e);
        }
    }
}
