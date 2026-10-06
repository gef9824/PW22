package it.biblioteca.catalogo.dto;

import it.biblioteca.catalogo.entity.Genere;

public record GenereDto(Short id, String nome) {

    public static GenereDto da(Genere g) {
        return new GenereDto(g.getId(), g.getNome());
    }
}
