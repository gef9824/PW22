package it.biblioteca.prenotazioni.dto;

import it.biblioteca.prenotazioni.entity.Risorsa;

/** Una risorsa libera in una fascia (EP-39). */
public record RisorsaLiberaDto(Short id, String codice, int capienza) {

    public static RisorsaLiberaDto da(Risorsa r) {
        return new RisorsaLiberaDto(r.getId(), r.getCodice(), r.getCapienza());
    }
}
