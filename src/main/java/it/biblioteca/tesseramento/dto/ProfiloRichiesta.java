package it.biblioteca.tesseramento.dto;

import it.biblioteca.comune.validation.EmailValida;

/** EP-13: l'utente modifica solo la propria email (API-12). */
public record ProfiloRichiesta(@EmailValida String email) {

    public ProfiloRichiesta {
        email = Normalizzazione.testo(email);
    }
}
