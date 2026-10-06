package it.biblioteca.catalogo.dto;

import it.biblioteca.catalogo.entity.Titolo;

/** Identificativo e testo del titolo, dentro {@link CopiaDto}. */
public record TitoloSinteticoDto(Integer id, String titolo) {

    public static TitoloSinteticoDto da(Titolo t) {
        return new TitoloSinteticoDto(t.getId(), t.getTitolo());
    }
}
