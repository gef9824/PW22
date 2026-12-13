package it.biblioteca.catalogo.dto;

import java.util.List;

/**
 * Una pagina di risultati più {@code terminiIgnorati}: i termini scartati perché più corti di 3 caratteri o
 * nella lista di parole ignorate di InnoDB, da segnalare all'utente.
 */
public record RisultatoRicerca(List<TitoloDto> contenuto, int pagina, int dimensione, long totaleElementi,
        int totalePagine, List<String> terminiIgnorati) {
}
