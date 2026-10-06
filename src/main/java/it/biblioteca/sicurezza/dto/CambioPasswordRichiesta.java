package it.biblioteca.sicurezza.dto;

import it.biblioteca.comune.validation.PasswordValida;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-03: la nuova password ha da 8 a 72 byte (RNF-09). */
public record CambioPasswordRichiesta(
        @NotBlank @Size(max = 200) String passwordAttuale,
        @PasswordValida String passwordNuova) {

    @Override
    public String toString() {
        return "CambioPasswordRichiesta[passwordAttuale=<omessa>, passwordNuova=<omessa>]";
    }
}
