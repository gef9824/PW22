package it.biblioteca.catalogo.controller;

import java.net.URI;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import it.biblioteca.catalogo.dto.AutoreDto;
import it.biblioteca.catalogo.dto.AutoreRichiesta;
import it.biblioteca.catalogo.dto.CopiaDto;
import it.biblioteca.catalogo.dto.CopiaRichiesta;
import it.biblioteca.catalogo.dto.CriterioRicerca;
import it.biblioteca.catalogo.dto.GenereDto;
import it.biblioteca.catalogo.dto.GenereRichiesta;
import it.biblioteca.catalogo.dto.OrdineRicerca;
import it.biblioteca.catalogo.dto.RisultatoRicerca;
import it.biblioteca.catalogo.dto.TitoloDto;
import it.biblioteca.catalogo.dto.TitoloRichiesta;
import it.biblioteca.catalogo.service.CopiaService;
import it.biblioteca.catalogo.service.TitoloService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** EP-20…EP-31: catalogo. Chi puo' chiamare cosa lo decide {@code RegoleDiAccesso} (ricerca e schede pubbliche). */
@RestController
@RequestMapping("/api/v1")
public class TitoloController {

    private final TitoloService titoloService;
    private final CopiaService copiaService;

    public TitoloController(TitoloService titoloService, CopiaService copiaService) {
        this.titoloService = titoloService;
        this.copiaService = copiaService;
    }

    /** EP-20. */
    @GetMapping("/titoli")
    public RisultatoRicerca cerca(
            @RequestParam(defaultValue = "TITOLO") CriterioRicerca criterio,
            @RequestParam(required = false) @Size(max = 200) String q,
            @RequestParam(required = false) @Min(1) @Max(65535) Integer genereId,
            @RequestParam(defaultValue = "false") boolean soloDisponibili,
            @RequestParam(defaultValue = "titolo") OrdineRicerca ordina,
            @RequestParam(defaultValue = "0") @Min(0) int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int dimensione) {
        return titoloService.cerca(criterio, q, genereId == null ? null : genereId.shortValue(), soloDisponibili,
                ordina, pagina, dimensione);
    }

    /** EP-21. */
    @GetMapping("/titoli/{id}")
    public TitoloDto scheda(@PathVariable Integer id) {
        return titoloService.scheda(id);
    }

    /** EP-22. */
    @GetMapping("/generi")
    public List<GenereDto> generi() {
        return titoloService.generi();
    }

    /** EP-23. */
    @GetMapping("/autori")
    public List<AutoreDto> autori(@RequestParam @NotBlank @Size(min = 2, max = 80) String q) {
        return titoloService.cercaAutori(q);
    }

    /** EP-24: 201 con Location (non esiste una lettura per id: e' il percorso della risorsa). */
    @PostMapping("/autori")
    public ResponseEntity<AutoreDto> creaAutore(@Valid @RequestBody AutoreRichiesta richiesta) {
        AutoreDto autore = titoloService.creaAutore(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/autori/" + autore.id())).body(autore);
    }

    /** EP-25. */
    @PostMapping("/generi")
    public ResponseEntity<GenereDto> creaGenere(@Valid @RequestBody GenereRichiesta richiesta) {
        GenereDto genere = titoloService.creaGenere(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/generi/" + genere.id())).body(genere);
    }

    /** EP-26. */
    @PostMapping("/titoli")
    public ResponseEntity<TitoloDto> inserisci(@Valid @RequestBody TitoloRichiesta richiesta) {
        TitoloDto titolo = titoloService.inserisci(richiesta);
        return ResponseEntity.created(URI.create("/api/v1/titoli/" + titolo.id())).body(titolo);
    }

    /** EP-27. */
    @PutMapping("/titoli/{id}")
    public TitoloDto modifica(@PathVariable Integer id, @Valid @RequestBody TitoloRichiesta richiesta) {
        return titoloService.modifica(id, richiesta);
    }

    /** EP-28. */
    @GetMapping("/titoli/{id}/copie")
    public List<CopiaDto> copie(@PathVariable Integer id) {
        return copiaService.elenca(id);
    }

    /** EP-29: Location sulla ricerca per codice di inventario (EP-31). */
    @PostMapping("/titoli/{id}/copie")
    public ResponseEntity<CopiaDto> aggiungiCopia(@PathVariable Integer id, @Valid @RequestBody CopiaRichiesta richiesta) {
        CopiaDto copia = copiaService.aggiungi(id, richiesta);
        return ResponseEntity.created(URI.create("/api/v1/copie?codiceInventario=" + copia.codiceInventario())).body(copia);
    }

    /** EP-30. */
    @PostMapping("/copie/{id}/ritiro")
    public CopiaDto ritira(@PathVariable Integer id) {
        return copiaService.ritira(id);
    }

    /** EP-31. */
    @GetMapping("/copie")
    public CopiaDto trovaCopia(@RequestParam @NotBlank @Size(max = 20) String codiceInventario) {
        return copiaService.trovaPerCodice(codiceInventario);
    }
}
