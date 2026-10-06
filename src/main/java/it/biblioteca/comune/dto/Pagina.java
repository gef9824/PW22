package it.biblioteca.comune.dto;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/** Risposta degli elenchi paginati (API-06). Serializzazione propria: il {@code Page} di Spring non esce mai. */
public record Pagina<T>(List<T> contenuto, int pagina, int dimensione, long totaleElementi, int totalePagine) {

    public static <E, T> Pagina<T> da(Page<E> pagina, Function<E, T> conversione) {
        return new Pagina<>(pagina.getContent().stream().map(conversione).toList(), pagina.getNumber(),
                pagina.getSize(), pagina.getTotalElements(), pagina.getTotalPages());
    }

    /** Come {@link #da(Page, Function)} quando il contenuto e' gia' stato convertito (ad esempio con dati aggiunti). */
    public static <T> Pagina<T> da(Page<?> origine, List<T> contenuto) {
        return new Pagina<>(contenuto, origine.getNumber(), origine.getSize(), origine.getTotalElements(),
                origine.getTotalPages());
    }
}
