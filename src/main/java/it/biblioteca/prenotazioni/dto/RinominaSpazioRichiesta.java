package it.biblioteca.prenotazioni.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-46: si rinomina lo spazio, il tipo non si cambia. */
public record RinominaSpazioRichiesta(@NotBlank @Size(max = 60) String nome) {

    public RinominaSpazioRichiesta {
        nome = nome == null ? null : nome.strip();
    }
}
