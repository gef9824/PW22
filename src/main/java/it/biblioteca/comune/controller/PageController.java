package it.biblioteca.comune.controller;

import java.util.Set;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Restituisce solo il guscio HTML delle pagine: non chiama i servizi e non contiene regole. I template stanno in
 * {@code templates/<modulo>/}; chi può aprire ogni percorso lo decide {@code RegoleDiAccesso}.
 */
@Controller
public class PageController {

    private final RoleHierarchy roleHierarchy;

    public PageController(RoleHierarchy roleHierarchy) {
        this.roleHierarchy = roleHierarchy;
    }

    /** Pagina iniziale di ciascun ruolo. */
    @GetMapping("/")
    public String home() {
        Set<String> ruoli = ruoli();
        return "redirect:" + MenuNavigazione.paginaIniziale(ruoli == null ? Set.<String>of() : ruoli);
    }

    @GetMapping("/accesso")
    public String accesso() {
        return "sicurezza/accesso";
    }

    /** Serve al visitatore; chi ha già effettuato l'accesso va alla sua pagina iniziale. */
    @GetMapping("/preiscrizione")
    public String preiscrizione() {
        Set<String> ruoli = ruoli();
        if (ruoli != null) {
            return "redirect:" + MenuNavigazione.paginaIniziale(ruoli);
        }
        return "tesseramento/preiscrizione";
    }

    /** Ricerca nel catalogo (pubblica). */
    @GetMapping("/catalogo")
    public String catalogo() {
        return "catalogo/ricerca";
    }

    /** Scheda del titolo; il numero è letto dal percorso dal JavaScript, un percorso non numerico non esiste. */
    @GetMapping("/catalogo/{id:\\d+}")
    public String schedaTitolo() {
        return "catalogo/scheda";
    }

    /** Disponibilità e prenotazione degli spazi (pubblica; prenota solo l'utente). */
    @GetMapping("/spazi")
    public String spazi() {
        return "prenotazioni/spazi";
    }

    @GetMapping("/me/prenotazioni")
    public String miePrenotazioni() {
        return "prenotazioni/mie";
    }

    @GetMapping("/me/prestiti")
    public String miePrestiti() {
        return "prestiti/miei";
    }

    @GetMapping("/me/profilo")
    public String profilo() {
        return "tesseramento/profilo";
    }

    /** Banco prestiti (operatore e bibliotecario). */
    @GetMapping("/prestiti/registra")
    public String banco() {
        return "prestiti/banco";
    }

    @GetMapping("/prestiti")
    public String prestitiInCorso() {
        return "prestiti/elenco";
    }

    @GetMapping("/prenotazioni/check-in")
    public String checkIn() {
        return "prenotazioni/check-in";
    }

    @GetMapping("/utenti")
    public String utenti() {
        return "tesseramento/utenti";
    }

    /** Nuovo utente, oppure correzione dei dati con {@code ?id=N}. */
    @GetMapping("/utenti/nuovo")
    public String nuovoUtente() {
        return "tesseramento/utente-nuovo";
    }

    /** Titoli e copie (bibliotecario). */
    @GetMapping("/titoli/gestione")
    public String gestioneTitoli() {
        return "catalogo/gestione";
    }

    /** Gestione degli spazi (amministratore). */
    @GetMapping("/spazi/gestione")
    public String gestioneSpazi() {
        return "prenotazioni/gestione-spazi";
    }

    /** Personale e ruoli (amministratore). */
    @GetMapping("/personale")
    public String personale() {
        return "tesseramento/personale";
    }

    /** Dashboard amministrativa (solo AMMINISTRATORE, deciso da {@code RegoleDiAccesso}). */
    @GetMapping("/dashboard")
    public String dashboard() {
        return "reportistica/dashboard";
    }

    /** Qualunque account. */
    @GetMapping("/password")
    public String password() {
        return "sicurezza/password";
    }

    private Set<String> ruoli() {
        return ModelloGuscio.ruoliDi(SecurityContextHolder.getContext().getAuthentication(), roleHierarchy);
    }
}
