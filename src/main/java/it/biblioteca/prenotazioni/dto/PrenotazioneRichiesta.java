package it.biblioteca.prenotazioni.dto;

import java.time.LocalDateTime;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * EP-40: l'utente e' quello del token (API-03). Il formato di {@code inizioFascia} ({@code AAAA-MM-GGThh:mm:ss}) si
 * controlla qui (400); il contenuto (ora piena, 9–18, non domenica) lo controlla il servizio (409 FASCIA_NON_VALIDA).
 */
public record PrenotazioneRichiesta(@NotNull @Positive @Max(32767) Integer risorsaId, @NotNull LocalDateTime inizioFascia) {
}
