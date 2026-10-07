package it.biblioteca.reportistica.controller;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.reportistica.dto.ReportDto.MancataPresentazione;
import it.biblioteca.reportistica.dto.ReportDto.NuoveIscrizioni;
import it.biblioteca.reportistica.dto.ReportDto.Occupazione;
import it.biblioteca.reportistica.dto.ReportDto.PrestitiInRitardo;
import it.biblioteca.reportistica.dto.ReportDto.PrestitiPerMese;
import it.biblioteca.reportistica.dto.ReportDto.TitoliPiuPrestati;
import it.biblioteca.reportistica.dto.ReportDto.UtentiAttivi;
import it.biblioteca.reportistica.service.ReportService;

/** EP-51…EP-57: i KPI della dashboard, solo per l'AMMINISTRATORE (vedi {@code RegoleDiAccesso}). Date nel formato {@code AAAA-MM-GG}. */
@RestController
@RequestMapping("/api/v1/report")
public class ReportController {

    private final ReportService servizio;

    public ReportController(ReportService servizio) {
        this.servizio = servizio;
    }

    /** EP-51. */
    @GetMapping("/utenti-attivi")
    public UtentiAttivi utentiAttivi() {
        return servizio.utentiAttivi();
    }

    /** EP-52. */
    @GetMapping("/prestiti-per-mese")
    public PrestitiPerMese prestitiPerMese(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a) {
        return servizio.prestitiPerMese(da, a);
    }

    /** EP-53. */
    @GetMapping("/prestiti-in-ritardo")
    public PrestitiInRitardo prestitiInRitardo() {
        return servizio.prestitiInRitardo();
    }

    /** EP-54. */
    @GetMapping("/occupazione")
    public Occupazione occupazione(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a) {
        return servizio.occupazione(da, a);
    }

    /** EP-55. */
    @GetMapping("/mancata-presentazione")
    public MancataPresentazione mancataPresentazione(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a) {
        return servizio.mancataPresentazione(da, a);
    }

    /** EP-56. */
    @GetMapping("/titoli-piu-prestati")
    public TitoliPiuPrestati titoliPiuPrestati(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a) {
        return servizio.titoliPiuPrestati(da, a);
    }

    /** EP-57. */
    @GetMapping("/nuove-iscrizioni")
    public NuoveIscrizioni nuoveIscrizioni(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate da,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate a) {
        return servizio.nuoveIscrizioni(da, a);
    }
}
