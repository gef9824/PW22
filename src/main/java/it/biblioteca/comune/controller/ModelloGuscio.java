package it.biblioteca.comune.controller;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import it.biblioteca.comune.controller.MenuNavigazione.Voce;
import it.biblioteca.tesseramento.entity.NomeRuolo;

/**
 * Dati che il guscio Thymeleaf (un solo frammento per menu e piede, V-20) trova in ogni pagina: le voci del menu
 * in base ai ruoli della sessione e le etichette dei ruoli. Non serve una libreria di integrazione con Spring Security.
 */
@ControllerAdvice
public class ModelloGuscio {

    private final RoleHierarchy roleHierarchy;

    public ModelloGuscio(RoleHierarchy roleHierarchy) {
        this.roleHierarchy = roleHierarchy;
    }

    /** Percorso della pagina, per evidenziare la voce attiva del menu. */
    @ModelAttribute("percorsoAttuale")
    public String percorsoAttuale(jakarta.servlet.http.HttpServletRequest richiesta) {
        return richiesta.getRequestURI();
    }

    @ModelAttribute("autenticato")
    public boolean autenticato() {
        return ruoliDellaSessione() != null;
    }

    @ModelAttribute("menu")
    public List<Voce> menu() {
        Set<NomeRuolo> ruoli = ruoliDellaSessione();
        return MenuNavigazione.perRuoli(ruoli == null ? EnumSet.noneOf(NomeRuolo.class) : ruoli);
    }

    /** Etichette dei ruoli assegnati all'account (quelli del token, senza l'espansione della gerarchia). */
    @ModelAttribute("etichettaRuoli")
    public String etichettaRuoli() {
        Set<NomeRuolo> ruoli = ruoliDellaSessione();
        if (ruoli == null) {
            return "";
        }
        Authentication autenticazione = SecurityContextHolder.getContext().getAuthentication();
        if (autenticazione.getPrincipal() instanceof org.springframework.security.oauth2.jwt.Jwt jwt) {
            ruoli = EnumSet.noneOf(NomeRuolo.class);
            ruoli.addAll(it.biblioteca.sicurezza.service.ServizioToken.ruoli(jwt));
        }
        return ruoli.stream().sorted().map(r -> switch (r) {
            case UTENTE -> "Utente";
            case OPERATORE -> "Operatore";
            case BIBLIOTECARIO -> "Bibliotecario";
            case AMMINISTRATORE -> "Amministratore";
        }).reduce((a, b) -> a + ", " + b).orElse("");
    }

    /** Ruoli della sessione con la gerarchia espansa; null per il visitatore. */
    Set<NomeRuolo> ruoliDellaSessione() {
        return ruoliDi(SecurityContextHolder.getContext().getAuthentication(), roleHierarchy);
    }

    static Set<NomeRuolo> ruoliDi(Authentication autenticazione, RoleHierarchy gerarchia) {
        if (autenticazione == null || !autenticazione.isAuthenticated()
                || autenticazione instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Set<NomeRuolo> ruoli = EnumSet.noneOf(NomeRuolo.class);
        for (GrantedAuthority autorita : gerarchia.getReachableGrantedAuthorities(autenticazione.getAuthorities())) {
            String nome = autorita.getAuthority();
            if (nome.startsWith("ROLE_")) {
                try {
                    ruoli.add(NomeRuolo.valueOf(nome.substring("ROLE_".length())));
                } catch (IllegalArgumentException e) {
                    // autorita' estranea ai ruoli dell'applicazione: ignorata
                }
            }
        }
        return ruoli;
    }
}
