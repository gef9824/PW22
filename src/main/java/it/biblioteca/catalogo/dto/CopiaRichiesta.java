package it.biblioteca.catalogo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** Da 1 a 20 caratteri tra lettere, cifre e trattino; il confronto non distingue le maiuscole. */
public record CopiaRichiesta(
        @NotBlank @Pattern(regexp = "[A-Za-z0-9-]{1,20}",
                message = "Il codice di inventario ha da 1 a 20 caratteri tra lettere, cifre e trattino.")
        String codiceInventario) {

    public CopiaRichiesta {
        codiceInventario = codiceInventario == null ? null : codiceInventario.strip();
    }
}
