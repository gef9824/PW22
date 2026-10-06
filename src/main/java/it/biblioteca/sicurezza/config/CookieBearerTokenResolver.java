package it.biblioteca.sicurezza.config;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.web.util.WebUtils;

import it.biblioteca.sicurezza.service.ServizioToken;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Legge il token dal cookie {@code BIBLIOTECA_TOKEN}, non dall'intestazione Authorization (A-02). Restituisce il token
 * solo se e' valido: un cookie scaduto o alterato equivale a nessun accesso, cosi' le pagine e le rotte pubbliche
 * restano raggiungibili (altrimenti il filtro dei token darebbe 401 anche a quelle) e le rotte protette danno il solito
 * 401.
 */
public class CookieBearerTokenResolver implements BearerTokenResolver {

    private final ServizioToken servizioToken;

    public CookieBearerTokenResolver(ServizioToken servizioToken) {
        this.servizioToken = servizioToken;
    }

    @Override
    public String resolve(HttpServletRequest richiesta) {
        if (servizioToken.leggi(richiesta).map(Jwt::getTokenValue).isEmpty()) {
            return null;
        }
        Cookie cookie = WebUtils.getCookie(richiesta, ServizioToken.COOKIE);
        return cookie == null ? null : cookie.getValue();
    }
}
