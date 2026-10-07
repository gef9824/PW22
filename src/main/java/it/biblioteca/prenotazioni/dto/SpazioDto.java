package it.biblioteca.prenotazioni.dto;

import java.util.List;

import it.biblioteca.prenotazioni.entity.Spazio;
import it.biblioteca.prenotazioni.entity.TipoSpazio;

/** Spazio con le sue risorse (EP-37, EP-45, EP-46). */
public record SpazioDto(Byte id, String nome, TipoSpazio tipo, List<RisorsaDto> risorse) {

    public static SpazioDto da(Spazio s, List<RisorsaDto> risorse) {
        return new SpazioDto(s.getId(), s.getNome(), s.getTipo(), risorse);
    }
}
