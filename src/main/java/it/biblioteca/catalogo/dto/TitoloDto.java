package it.biblioteca.catalogo.dto;

import java.util.Comparator;
import java.util.List;

import it.biblioteca.catalogo.entity.Titolo;

/**
 * Un solo record per la risorsa «titolo»: risultato della ricerca (EP-20), scheda (EP-21) e risposta di inserimento e
 * modifica (EP-26, EP-27). In 2.4 §2.4.3 erano due nomi con gli stessi campi ({@code TitoloRicercaDto},
 * {@code TitoloDettaglioDto}). {@code copieDisponibili}: non ritirate e senza prestito aperto (Q-03, RB-06);
 * {@code copieInServizio}: non ritirate.
 */
public record TitoloDto(Integer id, String titolo, List<AutoreDto> autori, String isbn, String editore,
        Integer annoPubblicazione, GenereDto genere, long copieDisponibili, long copieInServizio) {

    private static final Comparator<AutoreDto> ORDINE_AUTORI = Comparator
            .comparing(AutoreDto::cognome, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(a -> a.nome() == null ? "" : a.nome(), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(AutoreDto::id);

    public static TitoloDto da(Titolo t, long copieDisponibili, long copieInServizio) {
        Integer anno = t.getAnnoPubblicazione() == null ? null : t.getAnnoPubblicazione().intValue();
        return new TitoloDto(t.getId(), t.getTitolo(), t.getAutori().stream().map(AutoreDto::da).sorted(ORDINE_AUTORI).toList(),
                t.getIsbn(), t.getEditore(), anno, GenereDto.da(t.getGenere()), copieDisponibili, copieInServizio);
    }
}
