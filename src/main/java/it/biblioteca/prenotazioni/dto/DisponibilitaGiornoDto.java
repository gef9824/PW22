package it.biblioteca.prenotazioni.dto;

import java.time.LocalDate;
import java.util.List;

/** Disponibilità di uno spazio in un giorno. Di domenica {@code aperto} è falso e {@code fasce} è vuoto. */
public record DisponibilitaGiornoDto(LocalDate data, boolean aperto, List<FasciaDisponibilitaDto> fasce) {
}
