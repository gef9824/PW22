package it.biblioteca.tesseramento.dto;

import it.biblioteca.tesseramento.entity.Utente;

/** Dati minimi per riconoscere la persona e lo stato della tessera (EP-06). */
public record UtenteRicercaDto(Integer id, String nome, String cognome, String codiceFiscale, String email,
        TesseraDto tessera) {

    public static UtenteRicercaDto da(Utente u, TesseraDto tessera) {
        return new UtenteRicercaDto(u.getId(), u.getNome(), u.getCognome(), u.getCodiceFiscale(), u.getEmail(),
                tessera);
    }
}
