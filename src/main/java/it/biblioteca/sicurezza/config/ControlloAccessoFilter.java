package it.biblioteca.sicurezza.config;

import java.io.IOException;

import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.filter.OncePerRequestFilter;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.sicurezza.service.ServizioToken;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Applica l'ordine dei controlli dell'API prima del filtro CSRF (che nella catena di Spring Security viene prima
 * dell'autorizzazione e darebbe 403 anche a un visitatore):
 * <ol>
 * <li>401 {@code NON_AUTENTICATO} se il percorso non è raggiungibile senza accesso e non c'è un token valido;</li>
 * <li>403 {@code CAMBIO_PASSWORD_RICHIESTO} se il token porta {@code cambio_password}, su qualunque percorso di
 * {@code /api/v1} tranne accesso, uscita, cambio password e sessione; sulle pagine il browser va a /password;</li>
 * </ol>
 * poi proseguono CSRF (403), autorizzazione per ruolo (403) e il resto (400, servizio). La lista dei percorsi è
 * {@link RegoleDiAccesso}, la stessa dell'autorizzazione.
 */
public class ControlloAccessoFilter extends OncePerRequestFilter {

    private static final String PREFISSO_AUTENTICAZIONE = RegoleDiAccesso.API + "/autenticazione/";

    private final ServizioToken servizioToken;
    private final GestoreAccessi gestore;

    public ControlloAccessoFilter(ServizioToken servizioToken, GestoreAccessi gestore) {
        this.servizioToken = servizioToken;
        this.gestore = gestore;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest richiesta, HttpServletResponse risposta, FilterChain catena)
            throws ServletException, IOException {
        boolean api = GestoreAccessi.eApi(richiesta);
        Jwt jwt = servizioToken.leggi(richiesta).orElse(null);

        if (jwt == null) {
            if (!RegoleDiAccesso.senzaAccesso(richiesta)) {
                AuthenticationException e = new InsufficientAuthenticationException("Accesso richiesto");
                gestore.commence(richiesta, risposta, e);
                return;
            }
        } else if (ServizioToken.cambioPasswordRichiesto(jwt)) {
            if (api && !richiesta.getRequestURI().startsWith(PREFISSO_AUTENTICAZIONE)) {
                gestore.scrivi(richiesta, risposta, CodiceErrore.CAMBIO_PASSWORD_RICHIESTO);
                return;
            }
            if (!api && paginaDaDeviare(richiesta)) {
                risposta.sendRedirect("/password");
                return;
            }
        }
        catena.doFilter(richiesta, risposta);
    }

    /** Con la password provvisoria si possono aprire solo il cambio password, l'accesso e le risorse tecniche. */
    private static boolean paginaDaDeviare(HttpServletRequest richiesta) {
        String percorso = richiesta.getRequestURI();
        return !(percorso.equals("/password") || percorso.equals("/accesso") || percorso.startsWith("/webjars/")
                || percorso.startsWith("/css/") || percorso.startsWith("/js/") || percorso.startsWith("/img/")
                || percorso.equals("/favicon.ico") || percorso.startsWith("/error"));
    }
}
