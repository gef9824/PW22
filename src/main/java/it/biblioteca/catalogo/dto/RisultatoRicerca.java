package it.biblioteca.catalogo.dto;

import java.util.List;

/**
 * Risposta di EP-20: la pagina dei titoli (le cinque chiavi di {@code Pagina<T>}, API-06) piu' {@code terminiIgnorati}, i
 * termini scartati perche' di meno di 3 caratteri o nella lista di InnoDB (API-18), perche' l'interfaccia lo dica.
 */
public record RisultatoRicerca(List<TitoloDto> contenuto, int pagina, int dimensione, long totaleElementi,
        int totalePagine, List<String> terminiIgnorati) {
}
