package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;

import it.biblioteca.comune.validation.CodiceFiscaleValido;
import it.biblioteca.comune.validation.DataNascitaValida;
import it.biblioteca.comune.validation.EmailValida;
import it.biblioteca.comune.validation.PasswordValida;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-05: preiscrizione del visitatore. */
public record PreiscrizioneRichiesta(
        @NotBlank @Size(max = 60) String nome,
        @NotBlank @Size(max = 60) String cognome,
        @DataNascitaValida LocalDate dataNascita,
        @CodiceFiscaleValido String codiceFiscale,
        @EmailValida String email,
        @PasswordValida String password) {

    public PreiscrizioneRichiesta {
        nome = Normalizzazione.testo(nome);
        cognome = Normalizzazione.testo(cognome);
        codiceFiscale = Normalizzazione.codiceFiscale(codiceFiscale);
        email = Normalizzazione.testo(email);
    }

    @Override
    public String toString() {
        return "PreiscrizioneRichiesta[email=" + email + ", password=<omessa>]";
    }
}
