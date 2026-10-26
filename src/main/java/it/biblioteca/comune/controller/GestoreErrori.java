package it.biblioteca.comune.controller;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import it.biblioteca.comune.dto.ErroreDto;
import it.biblioteca.comune.dto.ErroreDto.CampoErrore;
import it.biblioteca.comune.exception.AccessoRifiutatoException;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RichiestaNonValidaException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;

/**
 * Unico punto in cui le eccezioni diventano risposte (C-10). Produce sempre un {@link ErroreDto};
 * 401 e 403 nascono dal filtro di sicurezza e usano lo stesso formato.
 */
@RestControllerAdvice
public class GestoreErrori {

    private static final Logger LOG = LoggerFactory.getLogger(GestoreErrori.class);

    private static final String PREFISSO_API = "/api/";

    /** Nome del vincolo di unicita' del database (V-06) -> codice 409. */
    private static final Map<String, CodiceErrore> VINCOLI = new LinkedHashMap<>();

    static {
        VINCOLI.put("uq_utente_cf", CodiceErrore.CODICE_FISCALE_GIA_REGISTRATO);
        VINCOLI.put("uq_utente_email", CodiceErrore.EMAIL_GIA_REGISTRATA);
        VINCOLI.put("uq_genere_nome", CodiceErrore.GENERE_GIA_PRESENTE);
        VINCOLI.put("uq_titolo_isbn", CodiceErrore.ISBN_GIA_PRESENTE);
        VINCOLI.put("uq_copia_inventario", CodiceErrore.CODICE_INVENTARIO_GIA_PRESENTE);
        VINCOLI.put("uq_prestito_copia_aperto", CodiceErrore.COPIA_GIA_IN_PRESTITO);
        VINCOLI.put("uq_spazio_nome", CodiceErrore.SPAZIO_GIA_PRESENTE);
        VINCOLI.put("uq_risorsa_codice", CodiceErrore.RISORSA_GIA_PRESENTE);
        VINCOLI.put("uq_prenotazione_slot", CodiceErrore.RISORSA_GIA_PRENOTATA);
        VINCOLI.put("uq_tessera_utente", CodiceErrore.TESSERA_GIA_ATTIVA);
    }

    private final Clock clock;

    public GestoreErrori(Clock clock) {
        this.clock = clock;
    }

    @ExceptionHandler(RisorsaNonTrovataException.class)
    public ResponseEntity<ErroreDto> risorsaNonTrovata(RisorsaNonTrovataException e, HttpServletRequest richiesta) {
        return risposta(e.getCodice(), e.getMessage(), richiesta, null);
    }

    @ExceptionHandler(RichiestaNonValidaException.class)
    public ResponseEntity<ErroreDto> richiestaNonValida(RichiestaNonValidaException e, HttpServletRequest richiesta) {
        return richiestaNonValida(richiesta, e.getCampi());
    }

    @ExceptionHandler(AccessoRifiutatoException.class)
    public ResponseEntity<ErroreDto> accessoRifiutato(AccessoRifiutatoException e, HttpServletRequest richiesta) {
        return risposta(e.getCodice(), e.getMessage(), richiesta, null);
    }

    @ExceptionHandler(RegolaDiBusinessViolataException.class)
    public ResponseEntity<ErroreDto> regolaViolata(RegolaDiBusinessViolataException e,
            HttpServletRequest richiesta) {
        return risposta(e.getCodice(), e.getMessage(), richiesta, null);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErroreDto> corpoNonValido(MethodArgumentNotValidException e,
            HttpServletRequest richiesta) {
        List<CampoErrore> campi = new ArrayList<>();
        for (FieldError errore : e.getBindingResult().getFieldErrors()) {
            campi.add(new CampoErrore(errore.getField(), errore.getDefaultMessage()));
        }
        for (ObjectError errore : e.getBindingResult().getGlobalErrors()) {
            campi.add(new CampoErrore(errore.getObjectName(), errore.getDefaultMessage()));
        }
        return richiestaNonValida(richiesta, campi);
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErroreDto> parametriNonValidi(HandlerMethodValidationException e,
            HttpServletRequest richiesta) {
        List<CampoErrore> campi = new ArrayList<>();
        e.getParameterValidationResults().forEach(risultato -> {
            String nome = risultato.getMethodParameter().getParameterName();
            risultato.getResolvableErrors().forEach(errore -> {
                String campo = errore instanceof FieldError fe ? fe.getField() : nome;
                campi.add(new CampoErrore(campo, errore.getDefaultMessage()));
            });
        });
        return richiestaNonValida(richiesta, campi);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErroreDto> vincoliViolati(ConstraintViolationException e, HttpServletRequest richiesta) {
        List<CampoErrore> campi = e.getConstraintViolations().stream()
                .map(v -> new CampoErrore(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return richiestaNonValida(richiesta, campi);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErroreDto> corpoIllegibile(HttpMessageNotReadableException e,
            HttpServletRequest richiesta) {
        return richiestaNonValida(richiesta, List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErroreDto> tipoErrato(MethodArgumentTypeMismatchException e,
            HttpServletRequest richiesta) {
        return richiestaNonValida(richiesta, List.of(new CampoErrore(e.getName(), "Valore non valido.")));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErroreDto> parametroMancante(MissingServletRequestParameterException e,
            HttpServletRequest richiesta) {
        return richiestaNonValida(richiesta, List.of(new CampoErrore(e.getParameterName(), "Parametro mancante.")));
    }

    /**
     * Una violazione di unicita' sfuggita ai controlli del servizio (concorrenza, V-09) diventa il 409 del vincolo
     * violato. Un vincolo non previsto non e' un errore del chiamante: e' un 500, di cui si registrano solo tipo e codice SQL
     * (il messaggio del database puo' contenere il valore duplicato, cioe' un dato personale).
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErroreDto> integritaViolata(DataIntegrityViolationException e,
            HttpServletRequest richiesta) {
        String messaggio = e.getMostSpecificCause().getMessage();
        if (messaggio != null) {
            String minuscolo = messaggio.toLowerCase();
            for (Map.Entry<String, CodiceErrore> vincolo : VINCOLI.entrySet()) {
                if (minuscolo.contains(vincolo.getKey())) {
                    LOG.debug("Vincolo {} violato, risposta {}", vincolo.getKey(), vincolo.getValue());
                    CodiceErrore codice = vincolo.getValue();
                    return risposta(codice, codice.messaggioPredefinito(), richiesta, null);
                }
            }
        }
        SQLException sql = e.getMostSpecificCause() instanceof SQLException s ? s : null;
        LOG.error("Vincolo non previsto su {} {}: {} (SQLState {}, codice {})", richiesta.getMethod(), richiesta.getRequestURI(),
                e.getClass().getSimpleName(), sql == null ? "?" : sql.getSQLState(), sql == null ? "?" : sql.getErrorCode());
        return erroreInterno(richiesta);
    }

    /**
     * Timeout di attesa di un blocco (MySQL 1205) o deadlock (1213): la transazione e' annullata per intero, quindi
     * riprovare e' sicuro. Si registra solo il tipo di eccezione, senza messaggio ne' dati; il client non riceve dettagli.
     */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErroreDto> conflittoDiConcorrenza(PessimisticLockingFailureException e,
            HttpServletRequest richiesta) {
        LOG.warn("Blocco non ottenuto su {} {}: {}", richiesta.getMethod(), richiesta.getRequestURI(), e.getClass().getSimpleName());
        CodiceErrore codice = CodiceErrore.CONFLITTO_DI_CONCORRENZA;
        return risposta(codice, codice.messaggioPredefinito(), richiesta, null);
    }

    /**
     * Ultimo gestore (C-10): un errore non previsto sulle API e' un 500 generico; metodo, percorso e stack trace vanno solo nel log.
     * Prosegue invece, con il suo stato, cio' che ne ha gia' uno (404, 405, 415...: {@link ErrorResponse}), 401 e 403 di Spring
     * Security, la connessione chiusa dal client e ogni errore fuori da {@code /api/} (la pagina di errore HTML).
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErroreDto> erroreNonPrevisto(Exception e, HttpServletRequest richiesta) throws Exception {
        if (e instanceof ErrorResponse || e instanceof AccessDeniedException || e instanceof AuthenticationException
                || e instanceof IOException || !richiesta.getRequestURI().startsWith(PREFISSO_API)) {
            throw e;
        }
        LOG.error("Errore non previsto su {} {}", richiesta.getMethod(), richiesta.getRequestURI(), e);
        return erroreInterno(richiesta);
    }

    private ResponseEntity<ErroreDto> erroreInterno(HttpServletRequest richiesta) {
        CodiceErrore codice = CodiceErrore.ERRORE_INTERNO;
        return risposta(codice, codice.messaggioPredefinito(), richiesta, null);
    }

    private ResponseEntity<ErroreDto> richiestaNonValida(HttpServletRequest richiesta, List<CampoErrore> campi) {
        CodiceErrore codice = CodiceErrore.RICHIESTA_NON_VALIDA;
        return risposta(codice, codice.messaggioPredefinito(), richiesta, campi);
    }

    private ResponseEntity<ErroreDto> risposta(CodiceErrore codice, String messaggio, HttpServletRequest richiesta,
            List<CampoErrore> campi) {
        if (codice.stato().is4xxClientError()) {
            // solo metodo, percorso (senza i parametri, che possono contenere dati personali), codice e nomi dei campi: mai i valori
            if (campi == null || campi.isEmpty()) {
                LOG.info("{} {} -> {} {}", richiesta.getMethod(), richiesta.getRequestURI(), codice.stato().value(), codice.name());
            } else {
                LOG.info("{} {} -> {} {}, campi: {}", richiesta.getMethod(), richiesta.getRequestURI(), codice.stato().value(),
                        codice.name(), campi.stream().map(CampoErrore::campo).toList());
            }
        }
        ErroreDto corpo = new ErroreDto(codice.name(), messaggio, LocalDateTime.now(clock),
                richiesta.getRequestURI(), campi);
        return ResponseEntity.status(codice.stato()).body(corpo);
    }
}
