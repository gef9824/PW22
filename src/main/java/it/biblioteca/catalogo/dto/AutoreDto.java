package it.biblioteca.catalogo.dto;

import it.biblioteca.catalogo.entity.Autore;

public record AutoreDto(Integer id, String cognome, String nome) {

    public static AutoreDto da(Autore a) {
        return new AutoreDto(a.getId(), a.getCognome(), a.getNome());
    }
}
