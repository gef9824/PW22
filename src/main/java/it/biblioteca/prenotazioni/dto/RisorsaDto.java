package it.biblioteca.prenotazioni.dto;

import it.biblioteca.prenotazioni.entity.Risorsa;

/** Un posto o una sala (EP-37, EP-47, EP-48, EP-50). */
public record RisorsaDto(Short id, String codice, int capienza, boolean attiva) {

    public static RisorsaDto da(Risorsa r) {
        return new RisorsaDto(r.getId(), r.getCodice(), r.getCapienza(), r.isAttiva());
    }
}
