package it.biblioteca.catalogo.dto;

/** Criterio della ricerca nel catalogo. {@code GENERE} usa {@code genereId}, non un testo. */
public enum CriterioRicerca {
    TITOLO, AUTORE, ISBN, GENERE
}
