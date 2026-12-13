package it.biblioteca.tesseramento.dto;

/** Risposta alla preiscrizione (201, senza Location). */
public record PreiscrizioneRisposta(Integer utenteId, TesseraDto tessera) {
}
