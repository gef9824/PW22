package it.biblioteca.comune.exception;

import org.springframework.http.HttpStatus;

/**
 * Catalogo dei codici applicativi di 2.4 piu' ERRORE_INTERNO (§2.4.5). Ogni codice ha uno stato HTTP fisso (D-11)
 * e il messaggio di esempio del catalogo, usato quando il servizio non ne fornisce uno piu' preciso.
 */
public enum CodiceErrore {

    // 400
    RICHIESTA_NON_VALIDA(HttpStatus.BAD_REQUEST, "Dati mancanti o non validi: vedi l'elenco dei campi."),

    // 401
    CREDENZIALI_ERRATE(HttpStatus.UNAUTHORIZED, "Email o password non corrette."),
    NON_AUTENTICATO(HttpStatus.UNAUTHORIZED, "Accesso richiesto."),

    // 403
    ACCESSO_NEGATO(HttpStatus.FORBIDDEN, "Non hai i permessi per questa operazione."),
    ACCOUNT_DISATTIVATO(HttpStatus.FORBIDDEN, "L'account è disattivato."),
    CAMBIO_PASSWORD_RICHIESTO(HttpStatus.FORBIDDEN, "Devi cambiare la password provvisoria prima di continuare."),

    // 404
    AUTORE_NON_TROVATO(HttpStatus.NOT_FOUND, "Autore inesistente."),
    COPIA_NON_TROVATA(HttpStatus.NOT_FOUND, "Nessuna copia con questo codice di inventario."),
    GENERE_NON_TROVATO(HttpStatus.NOT_FOUND, "Genere inesistente."),
    PRENOTAZIONE_NON_TROVATA(HttpStatus.NOT_FOUND, "Prenotazione inesistente."),
    PRESTITO_APERTO_NON_TROVATO(HttpStatus.NOT_FOUND, "La copia non ha prestiti aperti."),
    RISORSA_NON_TROVATA(HttpStatus.NOT_FOUND, "Risorsa inesistente."),
    SPAZIO_NON_TROVATO(HttpStatus.NOT_FOUND, "Spazio inesistente."),
    TITOLO_NON_TROVATO(HttpStatus.NOT_FOUND, "Titolo inesistente."),
    UTENTE_NON_TROVATO(HttpStatus.NOT_FOUND, "Utente inesistente."),

    // 409
    ANNULLAMENTO_OLTRE_LIMITE(HttpStatus.CONFLICT, "L'annullamento è possibile fino a 2 ore prima dell'inizio."),
    CAPIENZA_NON_COERENTE(HttpStatus.CONFLICT,
            "In una sala di lettura o di studio si prenota un posto singolo: capienza 1."),
    CHECKIN_NON_ANCORA_APERTO(HttpStatus.CONFLICT, "Il check-in si registra dall'inizio della fascia."),
    CHECKIN_SCADUTO(HttpStatus.CONFLICT, "Il termine per il check-in è scaduto."),
    CONFLITTO_DI_CONCORRENZA(HttpStatus.CONFLICT, "Un'altra operazione sta usando gli stessi dati: riprova tra qualche istante."),
    CODICE_FISCALE_GIA_REGISTRATO(HttpStatus.CONFLICT, "Il codice fiscale è già registrato."),
    CODICE_INVENTARIO_GIA_PRESENTE(HttpStatus.CONFLICT, "Il codice di inventario è già usato."),
    COPIA_CON_PRESTITO_APERTO(HttpStatus.CONFLICT,
            "La copia ha un prestito aperto: registra prima la restituzione."),
    COPIA_GIA_IN_PRESTITO(HttpStatus.CONFLICT, "La copia è già in prestito."),
    COPIA_RITIRATA(HttpStatus.CONFLICT, "La copia è ritirata dal servizio."),
    EMAIL_GIA_REGISTRATA(HttpStatus.CONFLICT, "L'email è già registrata."),
    FASCIA_GIA_INIZIATA(HttpStatus.CONFLICT, "La fascia è già iniziata."),
    FASCIA_NON_VALIDA(HttpStatus.CONFLICT,
            "La fascia non è un'ora piena tra le 9:00 e le 18:00, dal lunedì al sabato."),
    FASCIA_OLTRE_FINESTRA(HttpStatus.CONFLICT, "Si può prenotare solo entro i 7 giorni successivi."),
    GENERE_GIA_PRESENTE(HttpStatus.CONFLICT, "Esiste già un genere con questo nome."),
    ISBN_GIA_PRESENTE(HttpStatus.CONFLICT, "Esiste già un titolo con questo ISBN."),
    LIMITE_PRENOTAZIONI_GIORNO(HttpStatus.CONFLICT, "Hai già 4 prenotazioni non annullate in quel giorno."),
    LIMITE_PRESTITI_RAGGIUNTO(HttpStatus.CONFLICT, "L'utente ha già 5 prestiti aperti."),
    NESSUN_PRESTITO_APERTO(HttpStatus.CONFLICT,
            "La copia non ha un prestito aperto (restituzione già registrata?)."),
    PASSWORD_ATTUALE_ERRATA(HttpStatus.CONFLICT, "La password attuale non è corretta."),
    PASSWORD_NON_CAMBIATA(HttpStatus.CONFLICT, "La nuova password deve essere diversa dalla precedente."),
    PRENOTAZIONE_NON_CONFERMATA(HttpStatus.CONFLICT, "La prenotazione non è più confermata."),
    RINNOVO_NON_CONSENTITO(HttpStatus.CONFLICT,
            "Si rinnova solo una tessera attiva: questa è in attesa o assente."),
    RISORSA_GIA_PRENOTATA(HttpStatus.CONFLICT, "La risorsa è già prenotata in quella fascia."),
    RISORSA_GIA_PRESENTE(HttpStatus.CONFLICT, "Esiste già una risorsa con questo codice nello spazio."),
    RISORSA_NON_ATTIVA(HttpStatus.CONFLICT, "La risorsa è chiusa."),
    SPAZIO_GIA_PRESENTE(HttpStatus.CONFLICT, "Esiste già uno spazio con questo nome."),
    TESSERA_GIA_ATTIVA(HttpStatus.CONFLICT, "La tessera è già attiva."),
    TESSERA_NON_VALIDA(HttpStatus.CONFLICT, "La tessera non è valida."),
    ULTIMO_AMMINISTRATORE(HttpStatus.CONFLICT, "Deve restare almeno un amministratore attivo."),
    UTENTE_BLOCCATO_PER_RITARDO(HttpStatus.CONFLICT,
            "L'utente ha un prestito in ritardo da più di 15 giorni."),

    // 500
    ERRORE_INTERNO(HttpStatus.INTERNAL_SERVER_ERROR, "Si è verificato un errore interno. Riprova tra poco.");

    private final HttpStatus stato;
    private final String messaggioPredefinito;

    CodiceErrore(HttpStatus stato, String messaggioPredefinito) {
        this.stato = stato;
        this.messaggioPredefinito = messaggioPredefinito;
    }

    public HttpStatus stato() {
        return stato;
    }

    public String messaggioPredefinito() {
        return messaggioPredefinito;
    }
}
