package it.biblioteca.prenotazioni.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Chiusura automatica delle prenotazioni senza check-in. Il criterio e l'ora stanno in
 * {@link PrenotazioneService#chiudiScadute()}: se un giro fallisce, quello del minuto dopo riprova con lo stesso
 * criterio. Pensato per una sola istanza dell'applicazione.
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
