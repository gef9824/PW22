package it.biblioteca.prenotazioni.entity;

/** Tipo di spazio (RB-12): la modalita' di prenotazione deriva dal tipo. */
public enum TipoSpazio {
    /** Posto singolo. */
    SALA_LETTURA,
    /** Posto singolo. */
    SALA_STUDIO,
    /** La sala si prenota per intero: una sola risorsa con la capienza della sala. */
    SALA_GRUPPI;

    public boolean postoSingolo() {
        return this != SALA_GRUPPI;
    }
}
