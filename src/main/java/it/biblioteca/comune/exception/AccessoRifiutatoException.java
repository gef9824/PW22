package it.biblioteca.comune.exception;

import org.springframework.http.HttpStatus;

/**
 * Accesso rifiutato dal servizio di autenticazione: 401 {@code CREDENZIALI_ERRATE} o 403 {@code ACCOUNT_DISATTIVATO}.
 * Gli altri 401 e 403 nascono dal filtro di sicurezza e usano lo stesso {@code ErroreDto}.
 */
public class AccessoRifiutatoException extends RuntimeException {

    private final CodiceErrore codice;

    public AccessoRifiutatoException(CodiceErrore codice) {
        super(codice.messaggioPredefinito());
        if (codice.stato() != HttpStatus.UNAUTHORIZED && codice.stato() != HttpStatus.FORBIDDEN) {
            throw new IllegalArgumentException("Il codice " + codice + " non e' un 401 o un 403");
        }
        this.codice = codice;
    }

    public CodiceErrore getCodice() {
        return codice;
    }
}
