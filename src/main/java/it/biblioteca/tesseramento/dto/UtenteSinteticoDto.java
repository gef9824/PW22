package it.biblioteca.tesseramento.dto;

import it.biblioteca.tesseramento.entity.Utente;

public record UtenteSinteticoDto(Integer id, String nome, String cognome) {

    public static UtenteSinteticoDto da(Utente u) {
        return new UtenteSinteticoDto(u.getId(), u.getNome(), u.getCognome());
    }
}
