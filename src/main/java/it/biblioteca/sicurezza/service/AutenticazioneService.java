package it.biblioteca.sicurezza.service;

import java.nio.charset.StandardCharsets;
import java.util.List;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.exception.AccessoRifiutatoException;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.sicurezza.dto.AccessoRichiesta;
import it.biblioteca.sicurezza.dto.CambioPasswordRichiesta;
import it.biblioteca.sicurezza.dto.SessioneDto;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Utente;
import it.biblioteca.tesseramento.repository.UtenteRepository;

/** Accesso, cambio password e lettura della sessione (UC-18, UC-21; EP-01, EP-03, EP-04). */
@Service
public class AutenticazioneService {

    /** Esito dell'accesso o del cambio password: la sessione e il token da scrivere nel cookie. */
    public record Esito(SessioneDto sessione, String token) {
    }

    private final UtenteRepository utenti;
    private final PasswordEncoder passwordEncoder;
    private final ServizioToken servizioToken;
    /** Hash di una password qualunque: si confronta anche quando l'email non esiste, per non rivelarlo dai tempi. */
    private final String hashFittizio;

    public AutenticazioneService(UtenteRepository utenti, PasswordEncoder passwordEncoder,
            ServizioToken servizioToken) {
        this.utenti = utenti;
        this.passwordEncoder = passwordEncoder;
        this.servizioToken = servizioToken;
        this.hashFittizio = passwordEncoder.encode("password-fittizia-per-i-tempi");
    }

    /**
     * EP-01: il messaggio e' lo stesso per email inesistente e password errata; {@code ACCOUNT_DISATTIVATO} si da'
     * solo dopo aver verificato la password.
     */
    @Transactional(readOnly = true)
    public Esito accedi(AccessoRichiesta richiesta) {
        Utente utente = utenti.findByEmail(richiesta.email()).orElse(null);
        boolean corretta = passwordCorrisponde(richiesta.password(), utente != null ? utente.getPasswordHash() : hashFittizio);
        if (utente == null || !corretta) {
            throw new AccessoRifiutatoException(CodiceErrore.CREDENZIALI_ERRATE);
        }
        if (!utente.isAttivo()) {
            throw new AccessoRifiutatoException(CodiceErrore.ACCOUNT_DISATTIVATO);
        }
        String token = servizioToken.emetti(utente.getId(), utente.nomiRuoli(), utente.isCambioPasswordRichiesto());
        return new Esito(sessione(utente, utente.isCambioPasswordRichiesto()), token);
    }

    /**
     * EP-03: sostituisce la password e rilascia un nuovo token senza {@code cambio_password}. I ruoli restano quelli
     * del token attuale (valgono fino al prossimo accesso, §2.1.6).
     */
    @Transactional
    public Esito cambiaPassword(Integer utenteId, List<NomeRuolo> ruoliDelToken, CambioPasswordRichiesta richiesta) {
        Utente utente = utenti.findById(utenteId)
                .orElseThrow(() -> new AccessoRifiutatoException(CodiceErrore.NON_AUTENTICATO));
        if (!passwordCorrisponde(richiesta.passwordAttuale(), utente.getPasswordHash())) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.PASSWORD_ATTUALE_ERRATA);
        }
        if (passwordCorrisponde(richiesta.passwordNuova(), utente.getPasswordHash())) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.PASSWORD_NON_CAMBIATA);
        }
        utente.impostaPassword(passwordEncoder.encode(richiesta.passwordNuova()), false);
        utenti.flush();
        String token = servizioToken.emetti(utente.getId(), ruoliDelToken, false);
        return new Esito(sessione(utente, false), token);
    }

    /** EP-04: nome e cognome dal database, ruoli e stato della password dal token. */
    @Transactional(readOnly = true)
    public SessioneDto sessione(Integer utenteId, List<NomeRuolo> ruoliDelToken, boolean cambioPasswordRichiesto) {
        Utente utente = utenti.findById(utenteId)
                .orElseThrow(() -> new AccessoRifiutatoException(CodiceErrore.NON_AUTENTICATO));
        return new SessioneDto(utente.getId(), utente.getNome(), utente.getCognome(),
                ruoliDelToken.stream().sorted().toList(), cambioPasswordRichiesto);
    }

    private SessioneDto sessione(Utente utente, boolean cambioPasswordRichiesto) {
        return new SessioneDto(utente.getId(), utente.getNome(), utente.getCognome(),
                utente.nomiRuoli().stream().sorted().toList(), cambioPasswordRichiesto);
    }

    /** BCrypt non legge oltre 72 byte: una password piu' lunga non puo' essere quella salvata. */
    private boolean passwordCorrisponde(String password, String hash) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            return false;
        }
        return passwordEncoder.matches(password, hash);
    }
}
