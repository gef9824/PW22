package it.biblioteca.prenotazioni.dto;

/** La risorsa chiusa e il numero di prenotazioni confermate future, che restano valide e si gestiscono a mano. */
public record ChiusuraRisorsaDto(RisorsaDto risorsa, long prenotazioniFutureConfermate) {
}
