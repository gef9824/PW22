package it.biblioteca.tesseramento.dto;

/** EP-05: risposta alla preiscrizione (201, senza Location). */
public record PreiscrizioneRisposta(Integer utenteId, TesseraDto tessera) {
}
