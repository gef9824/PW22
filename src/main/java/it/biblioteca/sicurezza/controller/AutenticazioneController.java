package it.biblioteca.sicurezza.controller;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.sicurezza.dto.AccessoRichiesta;
import it.biblioteca.sicurezza.dto.CambioPasswordRichiesta;
import it.biblioteca.sicurezza.dto.SessioneDto;
import it.biblioteca.sicurezza.service.AutenticazioneService;
import it.biblioteca.sicurezza.service.AutenticazioneService.Esito;
import it.biblioteca.sicurezza.service.ServizioToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/** EP-01…EP-04. Il token viaggia solo nel cookie HttpOnly, mai nel corpo della risposta. */
@RestController
@RequestMapping("/api/v1/autenticazione")
public class AutenticazioneController {

    private final AutenticazioneService servizio;
    private final ServizioToken servizioToken;

    public AutenticazioneController(AutenticazioneService servizio, ServizioToken servizioToken) {
        this.servizio = servizio;
        this.servizioToken = servizioToken;
    }

    /** EP-01: 200 con la sessione e il cookie del token. */
    @PostMapping("/accesso")
    public ResponseEntity<SessioneDto> accedi(@Valid @RequestBody AccessoRichiesta richiesta,
            HttpServletRequest http) {
        Esito esito = servizio.accedi(richiesta);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, servizioToken.cookie(esito.token(), http).toString())
                .body(esito.sessione());
    }

    /** EP-02: 204 e cookie cancellato. Nessuna revoca lato server: il token resta valido fino alla scadenza (A-05). */
    @PostMapping("/uscita")
    public ResponseEntity<Void> esci(HttpServletRequest http) {
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, servizioToken.cookieDiUscita(http).toString())
                .build();
    }

    /** EP-03: 204 e nuovo cookie senza il claim {@code cambio_password}. */
    @PutMapping("/password")
    public ResponseEntity<Void> cambiaPassword(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CambioPasswordRichiesta richiesta, HttpServletRequest http) {
        Esito esito = servizio.cambiaPassword(ServizioToken.utenteId(jwt), ServizioToken.ruoli(jwt), richiesta);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, servizioToken.cookie(esito.token(), http).toString())
                .build();
    }

    /** EP-04. */
    @GetMapping("/sessione")
    public SessioneDto sessione(@AuthenticationPrincipal Jwt jwt) {
        return servizio.sessione(ServizioToken.utenteId(jwt), ServizioToken.ruoli(jwt),
                ServizioToken.cambioPasswordRichiesto(jwt));
    }
}
