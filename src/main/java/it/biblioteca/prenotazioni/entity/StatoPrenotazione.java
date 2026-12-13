package it.biblioteca.prenotazioni.entity;

/** Stati memorizzati della prenotazione. Confermata e utilizzata occupano la risorsa. */
public enum StatoPrenotazione {
    CONFERMATA, ANNULLATA, UTILIZZATA, MANCATA_PRESENTAZIONE
}
