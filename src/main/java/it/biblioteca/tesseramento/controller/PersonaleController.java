package it.biblioteca.tesseramento.controller;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.tesseramento.dto.AccountCreatoRisposta;
import it.biblioteca.tesseramento.dto.AccountDto;
import it.biblioteca.tesseramento.dto.NuovoAccountRichiesta;
import it.biblioteca.tesseramento.dto.RuoliRichiesta;
import it.biblioteca.tesseramento.service.AccountPersonaleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** Account del personale (solo AMMINISTRATORE, vedi {@code RegoleDiAccesso}). */
@RestController
@RequestMapping("/api/v1/personale")
public class PersonaleController {

    private final AccountPersonaleService servizio;

    public PersonaleController(AccountPersonaleService servizio) {
        this.servizio = servizio;
    }

    /** {@code q} facoltativo, come nella ricerca degli utenti. */
    @GetMapping
    public Pagina<AccountDto> elenca(
            @RequestParam(required = false) @Size(min = 2, max = 254) String q,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return servizio.elenca(q, pagina, dimensione);
    }

    @GetMapping("/{id}")
    public AccountDto scheda(@PathVariable Integer id) {
        return servizio.scheda(id);
    }

    /** 201 con Location e password provvisoria (mostrata solo qui). */
    @PostMapping
    public ResponseEntity<AccountCreatoRisposta> crea(@Valid @RequestBody NuovoAccountRichiesta richiesta) {
        AccountCreatoRisposta risposta = servizio.crea(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/personale/" + risposta.account().id())).body(risposta);
    }

    @PutMapping("/{id}/ruoli")
    public AccountDto assegnaRuoli(@PathVariable Integer id, @Valid @RequestBody RuoliRichiesta richiesta) {
        return servizio.assegnaRuoli(id, richiesta.ruoli());
    }

    @PostMapping("/{id}/disattivazione")
    public AccountDto disattiva(@PathVariable Integer id) {
        return servizio.disattiva(id);
    }

    @PostMapping("/{id}/riattivazione")
    public AccountDto riattiva(@PathVariable Integer id) {
        return servizio.riattiva(id);
    }
}
