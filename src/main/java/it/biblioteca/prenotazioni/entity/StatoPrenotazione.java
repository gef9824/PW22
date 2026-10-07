package it.biblioteca.prenotazioni.entity;

/** Stati memorizzati della prenotazione (ST-2). Confermata e utilizzata occupano la risorsa (RB-16). */
public enum StatoPrenotazione {
    CONFERMATA, ANNULLATA, UTILIZZATA, MANCATA_PRESENTAZIONE
}
