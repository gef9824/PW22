package it.biblioteca.prenotazioni.dto;

import java.time.LocalDate;
import java.util.List;

/** Risposta di EP-38. Di domenica {@code aperto} e' falso e {@code fasce} e' vuoto. */
public record DisponibilitaGiornoDto(LocalDate data, boolean aperto, List<FasciaDisponibilitaDto> fasce) {
}
