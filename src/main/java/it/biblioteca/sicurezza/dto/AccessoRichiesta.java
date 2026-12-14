package it.biblioteca.sicurezza.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** La password non si controlla per lunghezza minima: un valore sbagliato è solo CREDENZIALI_ERRATE. */
public record AccessoRichiesta(
        @NotBlank(message = "Inserisci l'email") @Size(max = 254) String email,
        @NotBlank(message = "Inserisci la password") @Size(max = 200) String password) {

    public AccessoRichiesta {
        email = email == null ? null : email.strip();
    }

    @Override
    public String toString() {
        return "AccessoRichiesta[email=" + email + ", password=<omessa>]";
    }
}
