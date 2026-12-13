package it.biblioteca.sicurezza.config;

import java.io.IOException;

import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Il token CSRF di Spring Security è "differito": il cookie {@code XSRF-TOKEN} viene scritto solo se qualcuno legge
 * il token. Questo filtro lo legge a ogni richiesta, così il cookie arriva già con la prima GET (anche della pagina
 * di accesso) e il JavaScript può rinviarlo in {@code X-XSRF-TOKEN}.
 */
public class CsrfCookieFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest richiesta, HttpServletResponse risposta, FilterChain catena)
            throws ServletException, IOException {
        CsrfToken token = (CsrfToken) richiesta.getAttribute(CsrfToken.class.getName());
        if (token != null) {
            token.getToken(); // forza la creazione e la scrittura del cookie
        }
        catena.doFilter(richiesta, risposta);
    }
}
