package it.biblioteca.comune.exception;

import org.springframework.http.HttpStatus;

/** L'identificativo o il codice richiesto non esiste: risponde 404 (C-10). */
public class RisorsaNonTrovataException extends RuntimeException {

    private final CodiceErrore codice;

    public RisorsaNonTrovataException(CodiceErrore codice) {
        super(codice.messaggioPredefinito());
        if (codice.stato() != HttpStatus.NOT_FOUND) {
            throw new IllegalArgumentException("Il codice " + codice + " non e' un 404");
        }
        this.codice = codice;
    }

    public CodiceErrore getCodice() {
        return codice;
    }
}
