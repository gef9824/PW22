package it.biblioteca.comune.controller;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import it.biblioteca.comune.controller.MenuNavigazione.Voce;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Dati che il guscio Thymeleaf (un solo frammento per menu e piede, V-20) trova in ogni pagina: le voci del menu
 * in base ai ruoli della sessione e le etichette dei ruoli. Non serve una libreria di integrazione con Spring Security.
 * Lavora con i nomi dei ruoli: {@code comune} non dipende dalle classi degli altri moduli (2.3).
 */
@ControllerAdvice
public class ModelloGuscio {

    private static final String PREFISSO = "ROLE_";
    /** Nome del claim con i ruoli assegnati all'account (lo scrive {@code ServizioToken} al momento dell'accesso). */
    private static final String CLAIM_RUOLI = "ruoli";

    private final RoleHierarchy roleHierarchy;

    public ModelloGuscio(RoleHierarchy roleHierarchy) {
        this.roleHierarchy = roleHierarchy;
    }

    /** Percorso della pagina, per evidenziare la voce attiva del menu. */
    @ModelAttribute("percorsoAttuale")
    public String percorsoAttuale(HttpServletRequest richiesta) {
        return richiesta.getRequestURI();
    }

    @ModelAttribute("autenticato")
    public boolean autenticato() {
        return ruoliDellaSessione() != null;
    }

    @ModelAttribute("menu")
    public List<Voce> menu() {
        Set<String> ruoli = ruoliDellaSessione();
        return MenuNavigazione.perRuoli(ruoli == null ? Set.of() : ruoli);
    }

    /** Etichette dei ruoli assegnati all'account (quelli del token, senza l'espansione della gerarchia). */
    @ModelAttribute("etichettaRuoli")
    public String etichettaRuoli() {
        Authentication autenticazione = SecurityContextHolder.getContext().getAuthentication();
        Set<String> ruoli = ruoliDi(autenticazione, roleHierarchy);
        if (ruoli == null) {
            return "";
        }
        if (autenticazione.getPrincipal() instanceof Jwt jwt && jwt.getClaimAsStringList(CLAIM_RUOLI) != null) {
            ruoli = new TreeSet<>(jwt.getClaimAsStringList(CLAIM_RUOLI));
        }
        return ruoli.stream().map(MenuNavigazione::etichetta).collect(Collectors.joining(", "));
    }

    /** Ruoli della sessione con la gerarchia espansa; null per il visitatore. */
    private Set<String> ruoliDellaSessione() {
        return ruoliDi(SecurityContextHolder.getContext().getAuthentication(), roleHierarchy);
    }

    /** Nomi dei ruoli (senza prefisso) dell'utente autenticato, con la gerarchia espansa; null se non c'e' accesso. */
    static Set<String> ruoliDi(Authentication autenticazione, RoleHierarchy gerarchia) {
        if (autenticazione == null || !autenticazione.isAuthenticated()
                || autenticazione instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Set<String> ruoli = new TreeSet<>();
        for (GrantedAuthority autorita : gerarchia.getReachableGrantedAuthorities(autenticazione.getAuthorities())) {
            String nome = autorita.getAuthority();
            if (nome.startsWith(PREFISSO)) {
                ruoli.add(nome.substring(PREFISSO.length()));
            }
        }
        return Collections.unmodifiableSet(ruoli);
    }
}
