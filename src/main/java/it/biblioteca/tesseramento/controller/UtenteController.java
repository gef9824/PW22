package it.biblioteca.tesseramento.controller;

import java.net.URI;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.tesseramento.dto.DatiAnagraficiRichiesta;
import it.biblioteca.tesseramento.dto.PreiscrizioneRichiesta;
import it.biblioteca.tesseramento.dto.PreiscrizioneRisposta;
import it.biblioteca.tesseramento.dto.ProfiloDto;
import it.biblioteca.tesseramento.dto.ProfiloRichiesta;
import it.biblioteca.tesseramento.dto.RegistrazioneRisposta;
import it.biblioteca.tesseramento.dto.TesseraDto;
import it.biblioteca.tesseramento.dto.UtenteDto;
import it.biblioteca.tesseramento.dto.UtenteRicercaDto;
import it.biblioteca.tesseramento.service.TesseraService;
import it.biblioteca.tesseramento.service.UtenteService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-05…EP-13: preiscrizione, utenti, tessere e profilo. Chi puo' chiamare cosa lo decide {@code RegoleDiAccesso}. */
@RestController
@RequestMapping("/api/v1")
public class UtenteController {

    private final UtenteService utenteService;
    private final TesseraService tesseraService;

    public UtenteController(UtenteService utenteService, TesseraService tesseraService) {
        this.utenteService = utenteService;
        this.tesseraService = tesseraService;
    }

    /** EP-05: 201 senza Location (l'anonimo non ha una risorsa da leggere). Solo da anonimo (API-11). */
    @PostMapping("/preiscrizioni")
    @ResponseStatus(HttpStatus.CREATED)
    public PreiscrizioneRisposta preiscrivi(@Valid @RequestBody PreiscrizioneRichiesta richiesta) {
        return utenteService.preiscrivi(richiesta);
    }

    /** EP-06. */
    @GetMapping("/utenti")
    public Pagina<UtenteRicercaDto> cerca(
            @RequestParam @NotBlank @Size(min = 2, max = 254) String q,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return utenteService.cerca(q, pagina, dimensione);
    }

    /** EP-07. */
    @GetMapping("/utenti/{id}")
    public UtenteDto scheda(@PathVariable Integer id) {
        return utenteService.scheda(id);
    }

    /** EP-08: 201 con Location e password provvisoria (mostrata solo qui). */
    @PostMapping("/utenti")
    public ResponseEntity<RegistrazioneRisposta> registra(@Valid @RequestBody DatiAnagraficiRichiesta richiesta) {
        RegistrazioneRisposta risposta = utenteService.registraAlloSportello(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/utenti/" + risposta.utente().id())).body(risposta);
    }

    /** EP-09. */
    @PutMapping("/utenti/{id}")
    public UtenteDto correggi(@PathVariable Integer id, @Valid @RequestBody DatiAnagraficiRichiesta richiesta) {
        return utenteService.correggi(id, richiesta);
    }

    /** EP-10. */
    @PostMapping("/utenti/{id}/tessera/attivazione")
    public TesseraDto attiva(@PathVariable Integer id) {
        return tesseraService.attiva(id);
    }

    /** EP-11. */
    @PostMapping("/utenti/{id}/tessera/rinnovo")
    public TesseraDto rinnova(@PathVariable Integer id) {
        return tesseraService.rinnova(id);
    }

    /** EP-12: l'utente e' sempre quello del token (API-03). */
    @GetMapping("/me/profilo")
    public ProfiloDto profilo(@AuthenticationPrincipal Jwt jwt) {
        return utenteService.profilo(ServizioToken.utenteId(jwt));
    }

    /** EP-13: solo l'email (API-12). */
    @PutMapping("/me/profilo")
    public ProfiloDto modificaProfilo(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ProfiloRichiesta richiesta) {
        return utenteService.cambiaEmail(ServizioToken.utenteId(jwt), richiesta);
    }
}
