package it.biblioteca.prenotazioni.controller;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.prenotazioni.dto.DisponibilitaGiornoDto;
import it.biblioteca.prenotazioni.dto.RisorsaLiberaDto;
import it.biblioteca.prenotazioni.service.DisponibilitaService;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** EP-38 ed EP-39: disponibilita' degli spazi, pubblica (UC-07). */
@RestController
@RequestMapping("/api/v1/disponibilita")
public class DisponibilitaController {

    private final DisponibilitaService servizio;

    public DisponibilitaController(DisponibilitaService servizio) {
        this.servizio = servizio;
    }

    /** EP-38: {@code data} nel formato {@code AAAA-MM-GG}. */
    @GetMapping("/fasce")
    public DisponibilitaGiornoDto fasce(@RequestParam @NotNull @Positive Integer spazioId,
            @RequestParam @NotNull @DateTimeFormat(iso = ISO.DATE) LocalDate data) {
        return servizio.fasce(spazioId, data);
    }

    /** EP-39: {@code inizioFascia} nel formato {@code AAAA-MM-GGThh:mm:ss}. */
    @GetMapping("/risorse")
    public List<RisorsaLiberaDto> risorse(@RequestParam @NotNull @Positive Integer spazioId,
            @RequestParam @NotNull @DateTimeFormat(iso = ISO.DATE_TIME) LocalDateTime inizioFascia) {
        return servizio.risorseLibere(spazioId, inizioFascia);
    }
}
