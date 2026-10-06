package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;
import java.util.Optional;

import it.biblioteca.tesseramento.entity.SituazioneTessera;
import it.biblioteca.tesseramento.entity.Tessera;

/** Situazione della tessera calcolata con l'orologio del servizio (Q-02). I campi non applicabili sono null. */
public record TesseraDto(SituazioneTessera situazione, LocalDate dataPrimaAttivazione, LocalDate dataScadenza) {

    public static TesseraDto da(Tessera tessera, LocalDate oggi) {
        return new TesseraDto(tessera.situazione(oggi), tessera.getDataPrimaAttivazione(), tessera.scadenza());
    }

    public static TesseraDto da(Optional<Tessera> tessera, LocalDate oggi) {
        return tessera.map(t -> da(t, oggi)).orElseGet(TesseraDto::assente);
    }

    public static TesseraDto assente() {
        return new TesseraDto(SituazioneTessera.ASSENTE, null, null);
    }
}
