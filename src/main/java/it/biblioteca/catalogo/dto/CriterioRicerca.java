package it.biblioteca.catalogo.dto;

/** Criterio di EP-20 (RF-CAT-01, RF-CAT-04). {@code GENERE} usa {@code genereId}, non un testo (API-18). */
public enum CriterioRicerca {
    TITOLO, AUTORE, ISBN, GENERE
}
