package it.biblioteca.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-25. */
public record GenereRichiesta(@NotBlank @Size(max = 60) String nome) {

    public GenereRichiesta {
        nome = nome == null ? null : nome.strip();
    }
}
