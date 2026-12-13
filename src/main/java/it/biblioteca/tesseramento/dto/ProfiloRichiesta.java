package it.biblioteca.tesseramento.dto;

import it.biblioteca.comune.validation.EmailValida;

/** L'utente modifica solo la propria email. */
public record ProfiloRichiesta(@EmailValida String email) {

    public ProfiloRichiesta {
        email = Normalizzazione.testo(email);
    }
}
