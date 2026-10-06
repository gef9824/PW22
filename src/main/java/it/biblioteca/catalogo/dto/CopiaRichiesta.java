package it.biblioteca.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** EP-29: da 1 a 20 caratteri tra lettere, cifre e trattino; il confronto non distingue le maiuscole (RB-05). */
public record CopiaRichiesta(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,20}",
                message = "Il codice di inventario ha da 1 a 20 caratteri tra lettere, cifre e trattino.")
        String codiceInventario) {

    public CopiaRichiesta {
        codiceInventario = codiceInventario == null ? null : codiceInventario.strip();
    }
}
