package it.biblioteca.prestiti.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code ritiraCopia} è facoltativo (predefinito falso): con vero la copia è ritirata nella stessa transazione. */
public record RestituzioneRichiesta(@NotBlank @Size(max = 20) String codiceInventario, Boolean ritiraCopia) {

    public RestituzioneRichiesta {
        codiceInventario = codiceInventario == null ? null : codiceInventario.strip();
    }

    public boolean ritira() {
        return Boolean.TRUE.equals(ritiraCopia);
    }
}
