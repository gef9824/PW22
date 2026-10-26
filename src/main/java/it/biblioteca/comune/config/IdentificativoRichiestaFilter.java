package it.biblioteca.comune.config;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Dà a ogni richiesta un identificativo ({@code X-Request-Id}): quello del browser se e' un UUID, altrimenti uno nuovo; lo
 * mette in MDC come {@code requestId} per i log, lo rimanda nella risposta e lo toglie a fine richiesta. Gira prima della
 * catena di sicurezza, cosi' anche le risposte 401 e 403 e i log del filtro di sicurezza lo portano.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class IdentificativoRichiestaFilter extends OncePerRequestFilter {

    public static final String INTESTAZIONE = "X-Request-Id";
    public static final String CHIAVE_MDC = "requestId";

    /** Solo la forma canonica a 36 caratteri: un valore libero nei log permetterebbe di falsificare delle righe. */
    private static final Pattern UUID_VALIDO = Pattern
            .compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    @Override
    protected void doFilterInternal(HttpServletRequest richiesta, HttpServletResponse risposta, FilterChain catena)
            throws ServletException, IOException {
        String ricevuto = richiesta.getHeader(INTESTAZIONE);
        String id = ricevuto != null && UUID_VALIDO.matcher(ricevuto).matches() ? ricevuto : UUID.randomUUID().toString();
        MDC.put(CHIAVE_MDC, id);
        risposta.setHeader(INTESTAZIONE, id);
        try {
            catena.doFilter(richiesta, risposta);
        } finally {
            MDC.remove(CHIAVE_MDC);
        }
    }
}
