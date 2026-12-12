package it.biblioteca.sicurezza.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import jakarta.servlet.http.HttpServletRequest;

/**
 * L'unica definizione di chi puo' chiamare che cosa: le 57 operazioni di 2.4 (matrice §2.4.6) e le 18 pagine di
 * 2.5 (§2.5.3). La stessa lista serve all'autorizzazione di Spring Security e al filtro che applica l'ordine dei
 * controlli (401, poi 403 della password provvisoria, poi il resto). Un percorso non elencato e' negato.
 *
 * <p>La gerarchia (BIBLIOTECARIO include OPERATORE) non si ripete qui: la espande il {@code RoleHierarchy}. Quindi
 * "OPERATORE" in questa lista significa "operatore e bibliotecario".
 */
public final class RegoleDiAccesso {

    public static final String API = "/api/v1";

    public enum Accesso {
        /** Aperto a tutti. */
        PUBBLICO,
        /** Solo chi non ha effettuato l'accesso (preiscrizione, API-11, V-13). */
        SOLO_ANONIMO,
        /** Qualunque account autenticato. */
        AUTENTICATO,
        /** Account con almeno uno dei ruoli indicati (dopo l'espansione della gerarchia). */
        RUOLI
    }

    public record Regola(HttpMethod metodo, String pattern, Accesso accesso, List<NomeRuolo> ruoli,
            RequestMatcher matcher) {
    }

    private static final List<Regola> REGOLE = new ArrayList<>();

    static {
        // ---- API: autenticazione (EP-01…EP-04)
        regola(HttpMethod.POST, API + "/autenticazione/accesso", Accesso.PUBBLICO);
        regola(HttpMethod.POST, API + "/autenticazione/uscita", Accesso.AUTENTICATO);
        regola(HttpMethod.PUT, API + "/autenticazione/password", Accesso.AUTENTICATO);
        regola(HttpMethod.GET, API + "/autenticazione/sessione", Accesso.AUTENTICATO);

        // ---- API: tesseramento e utenze (EP-05…EP-13)
        regola(HttpMethod.POST, API + "/preiscrizioni", Accesso.SOLO_ANONIMO);
        regola(HttpMethod.GET, API + "/utenti", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, API + "/utenti/{id}", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/utenti", NomeRuolo.OPERATORE);
        regola(HttpMethod.PUT, API + "/utenti/{id}", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/utenti/{id}/tessera/attivazione", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/utenti/{id}/tessera/rinnovo", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, API + "/me/profilo", NomeRuolo.UTENTE);
        regola(HttpMethod.PUT, API + "/me/profilo", NomeRuolo.UTENTE);

        // ---- API: account del personale (EP-14…EP-19)
        regola(HttpMethod.GET, API + "/personale", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/personale/{id}", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/personale", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.PUT, API + "/personale/{id}/ruoli", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/personale/{id}/disattivazione", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/personale/{id}/riattivazione", NomeRuolo.AMMINISTRATORE);

        // ---- API: catalogo (EP-20…EP-31)
        regola(HttpMethod.GET, API + "/titoli", Accesso.PUBBLICO);
        regola(HttpMethod.GET, API + "/titoli/{id}", Accesso.PUBBLICO);
        regola(HttpMethod.GET, API + "/generi", Accesso.PUBBLICO);
        regola(HttpMethod.GET, API + "/autori", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.POST, API + "/autori", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.POST, API + "/generi", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.POST, API + "/titoli", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.PUT, API + "/titoli/{id}", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.GET, API + "/titoli/{id}/copie", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.POST, API + "/titoli/{id}/copie", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.POST, API + "/copie/{id}/ritiro", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.GET, API + "/copie", NomeRuolo.OPERATORE);

        // ---- API: prestiti (EP-32…EP-36)
        regola(HttpMethod.POST, API + "/prestiti", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, API + "/prestiti/aperti", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/prestiti/restituzioni", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, API + "/prestiti", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, API + "/me/prestiti", NomeRuolo.UTENTE);

        // ---- API: spazi e prenotazioni (EP-37…EP-50)
        regola(HttpMethod.GET, API + "/spazi", Accesso.PUBBLICO);
        regola(HttpMethod.GET, API + "/disponibilita/fasce", Accesso.PUBBLICO);
        regola(HttpMethod.GET, API + "/disponibilita/risorse", Accesso.PUBBLICO);
        regola(HttpMethod.POST, API + "/prenotazioni", NomeRuolo.UTENTE);
        regola(HttpMethod.GET, API + "/me/prenotazioni", NomeRuolo.UTENTE);
        regola(HttpMethod.POST, API + "/prenotazioni/{id}/annullamento", NomeRuolo.UTENTE);
        regola(HttpMethod.GET, API + "/prenotazioni", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/prenotazioni/{id}/check-in", NomeRuolo.OPERATORE);
        regola(HttpMethod.POST, API + "/spazi", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.PUT, API + "/spazi/{id}", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/spazi/{id}/risorse", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.PUT, API + "/risorse/{id}", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/risorse/{id}/disattivazione", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.POST, API + "/risorse/{id}/attivazione", NomeRuolo.AMMINISTRATORE);

        // ---- API: reportistica (EP-51…EP-57)
        regola(HttpMethod.GET, API + "/report/utenti-attivi", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/prestiti-per-mese", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/prestiti-in-ritardo", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/occupazione", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/mancata-presentazione", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/titoli-piu-prestati", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, API + "/report/nuove-iscrizioni", NomeRuolo.AMMINISTRATORE);

        // ---- Pagine (S-01…S-18, G-04)
        regola(HttpMethod.GET, "/", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/accesso", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/preiscrizione", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/catalogo", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/catalogo/{id}", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/spazi", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/password", Accesso.AUTENTICATO);
        regola(HttpMethod.GET, "/me/prenotazioni", NomeRuolo.UTENTE);
        regola(HttpMethod.GET, "/me/prestiti", NomeRuolo.UTENTE);
        regola(HttpMethod.GET, "/me/profilo", NomeRuolo.UTENTE);
        regola(HttpMethod.GET, "/prestiti/registra", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, "/prestiti", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, "/prenotazioni/check-in", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, "/utenti", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, "/utenti/nuovo", NomeRuolo.OPERATORE);
        regola(HttpMethod.GET, "/titoli/gestione", NomeRuolo.BIBLIOTECARIO);
        regola(HttpMethod.GET, "/spazi/gestione", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, "/personale", NomeRuolo.AMMINISTRATORE);
        regola(HttpMethod.GET, "/dashboard", NomeRuolo.AMMINISTRATORE);

        // ---- Risorse statiche e pagine di errore (A-07)
        regola(HttpMethod.GET, "/webjars/**", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/css/**", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/js/**", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/img/**", Accesso.PUBBLICO);
        regola(HttpMethod.GET, "/favicon.ico", Accesso.PUBBLICO);
        regola(null, "/error", Accesso.PUBBLICO);
        regola(null, "/error/**", Accesso.PUBBLICO);
    }

    private RegoleDiAccesso() {
    }

    private static void regola(HttpMethod metodo, String pattern, Accesso accesso) {
        REGOLE.add(new Regola(metodo, pattern, accesso, List.of(), matcher(metodo, pattern)));
    }

    private static void regola(HttpMethod metodo, String pattern, NomeRuolo ruolo) {
        REGOLE.add(new Regola(metodo, pattern, Accesso.RUOLI, List.of(ruolo), matcher(metodo, pattern)));
    }

    private static RequestMatcher matcher(HttpMethod metodo, String pattern) {
        PathPatternRequestMatcher.Builder costruttore = PathPatternRequestMatcher.withDefaults();
        return metodo == null ? costruttore.matcher(pattern) : costruttore.matcher(metodo, pattern);
    }

    public static List<Regola> regole() {
        return List.copyOf(REGOLE);
    }

    /** La regola che si applica alla richiesta (la prima che corrisponde), se c'e'. */
    public static Optional<Regola> trova(HttpServletRequest richiesta) {
        return REGOLE.stream().filter(r -> r.matcher().matches(richiesta)).findFirst();
    }

    /** Raggiungibile senza accesso: PUBBLICO o SOLO_ANONIMO. Un percorso non elencato non lo e'. */
    public static boolean senzaAccesso(HttpServletRequest richiesta) {
        return trova(richiesta).map(r -> r.accesso() == Accesso.PUBBLICO || r.accesso() == Accesso.SOLO_ANONIMO)
                .orElse(false);
    }

    /** Applica le regole all'autorizzazione di Spring Security; tutto cio' che non e' elencato e' negato. */
    public static void applica(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry autorizzazioni) {
        for (Regola regola : REGOLE) {
            var uno = autorizzazioni.requestMatchers(regola.matcher());
            switch (regola.accesso()) {
                case PUBBLICO -> uno.permitAll();
                case SOLO_ANONIMO -> uno.anonymous();
                case AUTENTICATO -> uno.authenticated();
                case RUOLI -> uno.hasAnyRole(regola.ruoli().stream().map(Enum::name).toArray(String[]::new));
            }
        }
        autorizzazioni.anyRequest().denyAll();
    }
}
