package it.biblioteca.prenotazioni.controller;

import java.net.URI;
import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.comune.controller.UtenteCorrente;
import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.prenotazioni.dto.PrenotazioneDto;
import it.biblioteca.prenotazioni.dto.PrenotazioneRichiesta;
import it.biblioteca.prenotazioni.entity.StatoPrenotazione;
import it.biblioteca.prenotazioni.service.PrenotazioneService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** EP-40…EP-44. Chi puo' chiamare cosa lo decide {@code RegoleDiAccesso}. */
@RestController
@RequestMapping("/api/v1")
public class PrenotazioneController {

    private final PrenotazioneService servizio;

    public PrenotazioneController(PrenotazioneService servizio) {
        this.servizio = servizio;
    }

    /** EP-40: l'utente e' quello del token (API-03). 201 con Location sull'elenco delle proprie prenotazioni. */
    @PostMapping("/prenotazioni")
    public ResponseEntity<PrenotazioneDto> prenota(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody PrenotazioneRichiesta richiesta) {
        PrenotazioneDto prenotazione = servizio.prenota(UtenteCorrente.id(jwt), richiesta);
        return ResponseEntity.created(URI.create("/api/v1/me/prenotazioni?da="
                + prenotazione.inizioFascia().toLocalDate())).body(prenotazione);
    }

    /** EP-41. */
    @GetMapping("/me/prenotazioni")
    public Pagina<PrenotazioneDto> lePrenotazioni(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a,
            @RequestParam(required = false) StatoPrenotazione stato,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return servizio.lePrenotazioniDi(UtenteCorrente.id(jwt), da, a, stato, pagina, dimensione);
    }

    /** EP-42. */
    @PostMapping("/prenotazioni/{id}/annullamento")
    public PrenotazioneDto annulla(@AuthenticationPrincipal Jwt jwt, @PathVariable Integer id) {
        return servizio.annulla(UtenteCorrente.id(jwt), id);
    }

    /** EP-43. */
    @GetMapping("/prenotazioni")
    public Pagina<PrenotazioneDto> elenca(
            @RequestParam @NotNull @DateTimeFormat(iso = ISO.DATE) LocalDate data,
            @RequestParam(required = false) @Positive Integer spazioId,
            @RequestParam(required = false) @Positive Integer utenteId,
            @RequestParam(required = false) StatoPrenotazione stato,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return servizio.elenca(data, spazioId, utenteId, stato, pagina, dimensione);
    }

    /** EP-44. */
    @PostMapping("/prenotazioni/{id}/check-in")
    public PrenotazioneDto checkIn(@PathVariable Integer id) {
        return servizio.registraCheckIn(id);
    }
}
