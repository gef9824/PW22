package it.biblioteca.comune.controller;

import java.util.Set;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Unico {@code PageController} (2.1 §2.1.3, decisione del passo 3.3): restituisce solo il guscio HTML delle pagine di
 * 2.5, non chiama i servizi e non contiene regole. I template stanno in {@code templates/<modulo>/}; chi puo' aprire
 * ogni percorso lo decide {@code RegoleDiAccesso}, non questa classe.
 */
@Controller
public class PageController {

    private final RoleHierarchy roleHierarchy;

    public PageController(RoleHierarchy roleHierarchy) {
        this.roleHierarchy = roleHierarchy;
    }

    /** Pagina iniziale di ciascun ruolo (G-04). */
    @GetMapping("/")
    public String home() {
        Set<String> ruoli = ruoli();
        return "redirect:" + MenuNavigazione.paginaIniziale(ruoli == null ? Set.<String>of() : ruoli);
    }

    /** S-01. */
    @GetMapping("/accesso")
    public String accesso() {
        return "sicurezza/accesso";
    }

    /** S-02: serve al visitatore; chi ha gia' effettuato l'accesso va alla sua pagina iniziale. */
    @GetMapping("/preiscrizione")
    public String preiscrizione() {
        Set<String> ruoli = ruoli();
        if (ruoli != null) {
            return "redirect:" + MenuNavigazione.paginaIniziale(ruoli);
        }
        return "tesseramento/preiscrizione";
    }

    /** S-03: ricerca nel catalogo (pubblica). */
    @GetMapping("/catalogo")
    public String catalogo() {
        return "catalogo/ricerca";
    }

    /** S-04: scheda del titolo; il numero e' letto dal percorso dal JavaScript, un percorso non numerico non esiste. */
    @GetMapping("/catalogo/{id:\\d+}")
    public String schedaTitolo() {
        return "catalogo/scheda";
    }

    /** S-05: disponibilita' e prenotazione degli spazi (pubblica; prenota solo l'utente). */
    @GetMapping("/spazi")
    public String spazi() {
        return "prenotazioni/spazi";
    }

    /** S-06. */
    @GetMapping("/me/prenotazioni")
    public String miePrenotazioni() {
        return "prenotazioni/mie";
    }

    /** S-07. */
    @GetMapping("/me/prestiti")
    public String miePrestiti() {
        return "prestiti/miei";
    }

    /** S-08. */
    @GetMapping("/me/profilo")
    public String profilo() {
        return "tesseramento/profilo";
    }

    /** S-09: banco prestiti (operatore e bibliotecario). */
    @GetMapping("/prestiti/registra")
    public String banco() {
        return "prestiti/banco";
    }

    /** S-10. */
    @GetMapping("/prestiti")
    public String prestitiInCorso() {
        return "prestiti/elenco";
    }

    /** S-11. */
    @GetMapping("/prenotazioni/check-in")
    public String checkIn() {
        return "prenotazioni/check-in";
    }

    /** S-12. */
    @GetMapping("/utenti")
    public String utenti() {
        return "tesseramento/utenti";
    }

    /** S-13: nuovo utente, oppure correzione dei dati con {@code ?id=N}. */
    @GetMapping("/utenti/nuovo")
    public String nuovoUtente() {
        return "tesseramento/utente-nuovo";
    }

    /** S-14: titoli e copie (bibliotecario). */
    @GetMapping("/titoli/gestione")
    public String gestioneTitoli() {
        return "catalogo/gestione";
    }

    /** S-15: gestione degli spazi (amministratore). */
    @GetMapping("/spazi/gestione")
    public String gestioneSpazi() {
        return "prenotazioni/gestione-spazi";
    }

    /** S-16: personale e ruoli (amministratore). */
    @GetMapping("/personale")
    public String personale() {
        return "tesseramento/personale";
    }

    /** S-17: dashboard amministrativa (solo AMMINISTRATORE, deciso da {@code RegoleDiAccesso}). */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "reportistica/dashboard";
    }

    /** S-18: qualunque account. */
    @GetMapping("/password")
    public String password() {
        return "sicurezza/password";
    }

    private Set<String> ruoli() {
        return ModelloGuscio.ruoliDi(SecurityContextHolder.getContext().getAuthentication(), roleHierarchy);
    }
}
