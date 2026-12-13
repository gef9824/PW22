package it.biblioteca.tesseramento.entity;

/** Situazione calcolata della tessera (vedi TesseraDto). ASSENTE: l'utente non ha una tessera. */
public enum SituazioneTessera {
    ASSENTE, IN_ATTESA, VALIDA, SCADUTA
}
