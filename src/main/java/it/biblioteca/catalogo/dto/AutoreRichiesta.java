package it.biblioteca.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-24: il cognome e' obbligatorio, il nome facoltativo (enti, pseudonimi). */
public record AutoreRichiesta(@NotBlank @Size(max = 80) String cognome, @Size(max = 80) String nome) {

    public AutoreRichiesta {
        cognome = cognome == null ? null : cognome.strip();
        nome = nome == null || nome.isBlank() ? null : nome.strip();
    }
}
