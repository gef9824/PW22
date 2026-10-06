package it.biblioteca.prestiti.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** EP-32: l'operatore indica l'utente (l'identificativo e' un dato della richiesta) e la copia dal codice letto al banco. */
public record PrestitoRichiesta(@NotNull @Positive Integer utenteId, @NotBlank @Size(max = 20) String codiceInventario) {

    public PrestitoRichiesta {
        codiceInventario = codiceInventario == null ? null : codiceInventario.strip();
    }
}
