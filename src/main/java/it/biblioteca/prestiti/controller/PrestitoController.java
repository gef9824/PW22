package it.biblioteca.prestiti.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.comune.controller.UtenteCorrente;
import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.prestiti.dto.PrestitoDto;
import it.biblioteca.prestiti.dto.PrestitoPersonaleDto;
import it.biblioteca.prestiti.dto.PrestitoRichiesta;
import it.biblioteca.prestiti.dto.RestituzioneRichiesta;
import it.biblioteca.prestiti.dto.StatoPrestiti;
import it.biblioteca.prestiti.dto.StatoPrestitiPersonali;
import it.biblioteca.prestiti.service.PrestitoService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** EP-32…EP-36. Chi puo' chiamare cosa lo decide {@code RegoleDiAccesso}. */
@RestController
@RequestMapping("/api/v1")
public class PrestitoController {

    private final PrestitoService servizio;

    public PrestitoController(PrestitoService servizio) {
        this.servizio = servizio;
    }

    /** EP-32: 201 con Location sul prestito aperto della copia (EP-33). */
    @PostMapping("/prestiti")
    public ResponseEntity<PrestitoDto> registra(@Valid @RequestBody PrestitoRichiesta richiesta) {
        PrestitoDto prestito = servizio.registra(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/prestiti/aperti?codiceInventario="
                + prestito.copia().codiceInventario())).body(prestito);
    }

    /** EP-33. */
    @GetMapping("/prestiti/aperti")
    public PrestitoDto prestitoAperto(@RequestParam @NotBlank @Size(max = 20) String codiceInventario) {
        return servizio.prestitoAperto(codiceInventario);
    }

    /** EP-34. */
    @PostMapping("/prestiti/restituzioni")
    public PrestitoDto restituisci(@Valid @RequestBody RestituzioneRichiesta richiesta) {
        return servizio.restituisci(richiesta);
    }

    /** EP-35. */
    @GetMapping("/prestiti")
    public Pagina<PrestitoDto> elenca(
            @RequestParam(defaultValue = "APERTI") StatoPrestiti stato,
            @RequestParam(required = false) @Positive Integer utenteId,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return servizio.elenca(stato, utenteId, pagina, dimensione);
    }

    /** EP-36: l'utente e' quello del token (API-03). */
    @GetMapping("/me/prestiti")
    public Pagina<PrestitoPersonaleDto> iMiei(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "IN_CORSO") StatoPrestitiPersonali stato,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return servizio.iMiei(UtenteCorrente.id(jwt), stato, pagina, dimensione);
    }
}
