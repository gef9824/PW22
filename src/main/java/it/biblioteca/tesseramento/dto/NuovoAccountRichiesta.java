package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;
import java.util.List;

import it.biblioteca.comune.validation.CodiceFiscaleValido;
import it.biblioteca.comune.validation.DataNascitaValida;
import it.biblioteca.comune.validation.EmailValida;
import it.biblioteca.tesseramento.validation.RuoliPersonaleValidi;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-16: creazione di un account del personale. */
public record NuovoAccountRichiesta(
        @NotBlank @Size(max = 60) String nome,
        @NotBlank @Size(max = 60) String cognome,
        @DataNascitaValida LocalDate dataNascita,
        @CodiceFiscaleValido String codiceFiscale,
        @EmailValida String email,
        @RuoliPersonaleValidi List<NomeRuolo> ruoli) {

    public NuovoAccountRichiesta {
        nome = Normalizzazione.testo(nome);
        cognome = Normalizzazione.testo(cognome);
        codiceFiscale = Normalizzazione.codiceFiscale(codiceFiscale);
        email = Normalizzazione.testo(email);
    }
}
