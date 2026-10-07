package it.biblioteca.prenotazioni.dto;

/**
 * Risposta di EP-49: la risorsa chiusa e il numero delle prenotazioni confermate che non sono ancora iniziate. Restano
 * valide: la loro gestione e' manuale (API-15, G-11).
 */
public record ChiusuraRisorsaDto(RisorsaDto risorsa, long prenotazioniFutureConfermate) {
}
