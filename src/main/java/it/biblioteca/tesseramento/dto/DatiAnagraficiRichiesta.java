package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;

import it.biblioteca.comune.validation.CodiceFiscaleValido;
import it.biblioteca.comune.validation.DataNascitaValida;
import it.biblioteca.comune.validation.EmailValida;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-08 (registrazione allo sportello) ed EP-09 (correzione): i cinque dati anagrafici. */
public record DatiAnagraficiRichiesta(
        @NotBlank @Size(max = 60) String nome,
        @NotBlank @Size(max = 60) String cognome,
        @DataNascitaValida LocalDate dataNascita,
        @CodiceFiscaleValido String codiceFiscale,
        @EmailValida String email) {

    public DatiAnagraficiRichiesta {
        nome = Normalizzazione.testo(nome);
        cognome = Normalizzazione.testo(cognome);
        codiceFiscale = Normalizzazione.codiceFiscale(codiceFiscale);
        email = Normalizzazione.testo(email);
    }
}
