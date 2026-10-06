package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;

import it.biblioteca.tesseramento.entity.Utente;

/** Il proprio profilo (EP-12, EP-13). */
public record ProfiloDto(Integer id, String nome, String cognome, LocalDate dataNascita, String codiceFiscale,
        String email, TesseraDto tessera) {

    public static ProfiloDto da(Utente u, TesseraDto tessera) {
        return new ProfiloDto(u.getId(), u.getNome(), u.getCognome(), u.getDataNascita(), u.getCodiceFiscale(),
                u.getEmail(), tessera);
    }
}
