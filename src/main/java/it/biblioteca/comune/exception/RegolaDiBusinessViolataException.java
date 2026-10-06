package it.biblioteca.comune.exception;

import org.springframework.http.HttpStatus;

/** Una regola di business o un vincolo di unicita' non e' rispettato: risponde 409 (C-10). */
public class RegolaDiBusinessViolataException extends RuntimeException {

    private final CodiceErrore codice;

    public RegolaDiBusinessViolataException(CodiceErrore codice) {
        this(codice, codice.messaggioPredefinito());
    }

    public RegolaDiBusinessViolataException(CodiceErrore codice, String messaggio) {
        super(messaggio);
        if (codice.stato() != HttpStatus.CONFLICT) {
            throw new IllegalArgumentException("Il codice " + codice + " non e' un 409");
        }
        this.codice = codice;
    }

    public CodiceErrore getCodice() {
        return codice;
    }
}
