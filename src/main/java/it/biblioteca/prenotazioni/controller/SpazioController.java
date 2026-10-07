package it.biblioteca.prenotazioni.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.prenotazioni.dto.ChiusuraRisorsaDto;
import it.biblioteca.prenotazioni.dto.RinominaSpazioRichiesta;
import it.biblioteca.prenotazioni.dto.RisorsaDto;
import it.biblioteca.prenotazioni.dto.RisorsaRichiesta;
import it.biblioteca.prenotazioni.dto.SpazioDto;
import it.biblioteca.prenotazioni.dto.SpazioRichiesta;
import it.biblioteca.prenotazioni.service.SpazioService;
import jakarta.validation.Valid;

/** EP-37 (pubblico) ed EP-45…EP-50 (solo AMMINISTRATORE, vedi {@code RegoleDiAccesso}). */
@RestController
@RequestMapping("/api/v1")
public class SpazioController {

    private final SpazioService servizio;

    public SpazioController(SpazioService servizio) {
        this.servizio = servizio;
    }

    /** EP-37. */
    @GetMapping("/spazi")
    public List<SpazioDto> elenca() {
        return servizio.elenca();
    }

    /** EP-45: 201 con Location (non esiste una lettura per id: e' il percorso della risorsa). */
    @PostMapping("/spazi")
    public ResponseEntity<SpazioDto> crea(@Valid @RequestBody SpazioRichiesta richiesta) {
        SpazioDto spazio = servizio.crea(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/spazi/" + spazio.id())).body(spazio);
    }

    /** EP-46. */
    @PutMapping("/spazi/{id}")
    public SpazioDto rinomina(@PathVariable Integer id, @Valid @RequestBody RinominaSpazioRichiesta richiesta) {
        return servizio.rinomina(id, richiesta);
    }

    /** EP-47. */
    @PostMapping("/spazi/{id}/risorse")
    public ResponseEntity<RisorsaDto> aggiungiRisorsa(@PathVariable Integer id, @Valid @RequestBody RisorsaRichiesta richiesta) {
        RisorsaDto risorsa = servizio.aggiungiRisorsa(id, richiesta);
        return ResponseEntity.created(URI.create("/api/v1/risorse/" + risorsa.id())).body(risorsa);
    }

    /** EP-48. */
    @PutMapping("/risorse/{id}")
    public RisorsaDto modificaRisorsa(@PathVariable Integer id, @Valid @RequestBody RisorsaRichiesta richiesta) {
        return servizio.modificaRisorsa(id, richiesta);
    }

    /** EP-49. */
    @PostMapping("/risorse/{id}/disattivazione")
    public ChiusuraRisorsaDto disattiva(@PathVariable Integer id) {
        return servizio.disattiva(id);
    }

    /** EP-50. */
    @PostMapping("/risorse/{id}/attivazione")
    public RisorsaDto attiva(@PathVariable Integer id) {
        return servizio.attiva(id);
    }
}
