package it.biblioteca.sicurezza.config;

import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;

import it.biblioteca.comune.dto.ErroreDto;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.sicurezza.service.ServizioToken;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Risposte di 401 e 403 prodotte dal filtro di sicurezza (C-10, API-05): sulle API il solito {@link ErroreDto};
 * sulle pagine il 401 reindirizza a /accesso e il 403 mostra la pagina di errore.
 */
public class GestoreAccessi implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final ServizioToken servizioToken;

    public GestoreAccessi(JsonMapper jsonMapper, Clock clock, ServizioToken servizioToken) {
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.servizioToken = servizioToken;
    }

    public static boolean eApi(HttpServletRequest richiesta) {
        return richiesta.getRequestURI().startsWith(RegoleDiAccesso.API + "/");
    }

    /** 401: manca l'accesso (o il token e' scaduto). */
    @Override
    public void commence(HttpServletRequest richiesta, HttpServletResponse risposta,
            AuthenticationException eccezione) throws IOException {
        if (eApi(richiesta)) {
            scrivi(richiesta, risposta, CodiceErrore.NON_AUTENTICATO);
        } else {
            // se c'era un cookie ormai non valido la sessione e' scaduta (G-05)
            risposta.sendRedirect(servizioToken.haCookie(richiesta) ? "/accesso?scaduta" : "/accesso");
        }
    }

    /** 403: ruolo non ammesso o token CSRF mancante o errato. */
    @Override
    public void handle(HttpServletRequest richiesta, HttpServletResponse risposta,
            AccessDeniedException eccezione) throws IOException {
        if (eApi(richiesta)) {
            scrivi(richiesta, risposta, CodiceErrore.ACCESSO_NEGATO);
        } else {
            risposta.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    /** Scrive un {@link ErroreDto} con il codice indicato e lo stato HTTP del codice. */
    public void scrivi(HttpServletRequest richiesta, HttpServletResponse risposta, CodiceErrore codice)
            throws IOException {
        HttpStatus stato = codice.stato();
        risposta.setStatus(stato.value());
        risposta.setContentType(MediaType.APPLICATION_JSON_VALUE);
        risposta.setCharacterEncoding("UTF-8");
        ErroreDto corpo = new ErroreDto(codice.name(), codice.messaggioPredefinito(), LocalDateTime.now(clock),
                richiesta.getRequestURI(), null);
        risposta.getWriter().write(jsonMapper.writeValueAsString(corpo));
    }
}
