package it.biblioteca.prestiti.dto;

import java.time.LocalDate;

import it.biblioteca.prestiti.entity.Prestito;
import it.biblioteca.tesseramento.dto.UtenteSinteticoDto;

/**
 * Prestito visto dal personale (EP-32, EP-33, EP-34, EP-35). {@code dataScadenza} e' inizio piu' 30 giorni (RB-09);
 * {@code inRitardo} e {@code giorniDiRitardo} valgono per i prestiti aperti, calcolati con la data letta dal servizio.
 */
public record PrestitoDto(Integer id, UtenteSinteticoDto utente, CopiaPrestataDto copia, LocalDate dataInizio,
        LocalDate dataScadenza, LocalDate dataRestituzione, boolean inRitardo, int giorniDiRitardo) {

    public static PrestitoDto da(Prestito p, LocalDate oggi) {
        return new PrestitoDto(p.getId(), UtenteSinteticoDto.da(p.getUtente()), CopiaPrestataDto.da(p.getCopia()),
                p.getDataInizio(), p.scadenza(), p.getDataRestituzione(), p.inRitardo(oggi), p.giorniDiRitardo(oggi));
    }
}
