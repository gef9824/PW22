package it.biblioteca.prenotazioni.dto;

import it.biblioteca.prenotazioni.entity.TipoSpazio;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** EP-45: nuovo spazio. */
public record SpazioRichiesta(@NotBlank @Size(max = 60) String nome, @NotNull TipoSpazio tipo) {

    public SpazioRichiesta {
        nome = nome == null ? null : nome.strip();
    }
}
