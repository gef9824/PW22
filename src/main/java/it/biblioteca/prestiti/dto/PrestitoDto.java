package it.biblioteca.prestiti.dto;

import java.time.LocalDate;

import it.biblioteca.prestiti.entity.Prestito;
import it.biblioteca.tesseramento.dto.UtenteSinteticoDto;

/**
 * Prestito visto dal personale. {@code dataScadenza} è inizio più 30 giorni;
 * {@code inRitardo} e {@code giorniDiRitardo} valgono per i prestiti aperti, calcolati con la data letta dal servizio.
 */
public record PrestitoDto(Integer id, UtenteSinteticoDto utente, CopiaPrestataDto copia, LocalDate dataInizio,
        LocalDate dataScadenza, LocalDate dataRestituzione, boolean inRitardo, int giorniDiRitardo) {

    public static PrestitoDto da(Prestito p, LocalDate oggi) {
        return new PrestitoDto(p.getId(), UtenteSinteticoDto.da(p.getUtente()), CopiaPrestataDto.da(p.getCopia()),
                p.getDataInizio(), p.scadenza(), p.getDataRestituzione(), p.inRitardo(oggi), p.giorniDiRitardo(oggi));
    }
}
