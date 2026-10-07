package it.biblioteca.prenotazioni.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** EP-47 ed EP-48: codice (al massimo 20 caratteri) e capienza (da 1 in su). La coerenza con il tipo di spazio e' di RB-12. */
public record RisorsaRichiesta(@NotBlank @Size(max = 20) String codice, @NotNull @Min(1) @Max(32767) Integer capienza) {

    public RisorsaRichiesta {
        codice = codice == null ? null : codice.strip();
    }
}
