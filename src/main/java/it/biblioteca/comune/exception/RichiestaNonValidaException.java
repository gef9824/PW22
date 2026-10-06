package it.biblioteca.comune.exception;

import java.util.List;

import it.biblioteca.comune.dto.ErroreDto.CampoErrore;

/**
 * Dati della richiesta non validi per una regola di formato che si controlla nel servizio perche' dipende da piu'
 * campi insieme (ad esempio il testo obbligatorio per alcuni criteri di ricerca): risponde 400 con l'elenco dei campi,
 * come la validazione dei corpi (C-10).
 */
public class RichiestaNonValidaException extends RuntimeException {

    private final transient List<CampoErrore> campi;

    public RichiestaNonValidaException(String campo, String messaggio) {
        super(messaggio);
        this.campi = List.of(new CampoErrore(campo, messaggio));
    }

    public List<CampoErrore> getCampi() {
        return campi;
    }
}
