package it.biblioteca.prestiti.dto;

import java.time.LocalDate;

import it.biblioteca.prestiti.entity.Prestito;

/** Come {@link PrestitoDto} senza l'utente: i propri prestiti e lo storico letture (EP-36). */
public record PrestitoPersonaleDto(Integer id, CopiaPrestataDto copia, LocalDate dataInizio, LocalDate dataScadenza,
        LocalDate dataRestituzione, boolean inRitardo, int giorniDiRitardo) {

    public static PrestitoPersonaleDto da(Prestito p, LocalDate oggi) {
        return new PrestitoPersonaleDto(p.getId(), CopiaPrestataDto.da(p.getCopia()), p.getDataInizio(), p.scadenza(),
                p.getDataRestituzione(), p.inRitardo(oggi), p.giorniDiRitardo(oggi));
    }
}
