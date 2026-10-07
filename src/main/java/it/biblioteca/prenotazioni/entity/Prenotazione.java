package it.biblioteca.prenotazioni.entity;

import java.time.LocalDateTime;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.tesseramento.entity.Utente;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Prenotazione di una risorsa in una fascia (ST-2). Le regole che dipendono solo dai suoi dati stanno qui (C-02); i
 * metodi non leggono l'orologio, ricevono {@code ora} (C-03). La colonna {@code slot_occupato}, che regge l'indice
 * univoco di RB-16, e' generata dal database e non compare nella classe.
 */
@Entity
@Table(name = "prenotazione")
public class Prenotazione {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utente_id", nullable = false)
    private Utente utente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "risorsa_id", nullable = false)
    private Risorsa risorsa;

    @Column(name = "inizio_fascia", nullable = false)
    private LocalDateTime inizioFascia;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatoPrenotazione stato = StatoPrenotazione.CONFERMATA;

    @Column(name = "creata_il", nullable = false)
    private LocalDateTime creataIl;

    @Column(name = "annullata_il")
    private LocalDateTime annullataIl;

    @Column(name = "check_in_il")
    private LocalDateTime checkInIl;

    protected Prenotazione() {
    }

    /** Nuova prenotazione confermata. */
    public Prenotazione(Utente utente, Risorsa risorsa, Fascia fascia, LocalDateTime creataIl) {
        this.utente = utente;
        this.risorsa = risorsa;
        this.inizioFascia = fascia.inizio();
        this.creataIl = creataIl;
    }

    public Integer getId() {
        return id;
    }

    public Utente getUtente() {
        return utente;
    }

    public Risorsa getRisorsa() {
        return risorsa;
    }

    public LocalDateTime getInizioFascia() {
        return inizioFascia;
    }

    public StatoPrenotazione getStato() {
        return stato;
    }

    public LocalDateTime getCreataIl() {
        return creataIl;
    }

    public LocalDateTime getAnnullataIl() {
        return annullataIl;
    }

    public LocalDateTime getCheckInIl() {
        return checkInIl;
    }

    public Fascia fascia() {
        return new Fascia(inizioFascia);
    }

    /** Si puo' ancora annullare: confermata e {@code ora < inizio - 119 minuti} (RB-17). */
    public boolean annullabile(LocalDateTime ora) {
        return stato == StatoPrenotazione.CONFERMATA && fascia().annullabile(ora);
    }

    /**
     * Annullamento (ST-2, RB-17): solo da CONFERMATA (409 {@code PRENOTAZIONE_NON_CONFERMATA}) e fino a 2 ore prima, al
     * minuto (409 {@code ANNULLAMENTO_OLTRE_LIMITE}). La risorsa torna libera.
     */
    public void annulla(LocalDateTime ora) {
        richiediConfermata();
        if (!fascia().annullabile(ora)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.ANNULLAMENTO_OLTRE_LIMITE);
        }
        stato = StatoPrenotazione.ANNULLATA;
        annullataIl = ora;
    }

    /**
     * Check-in (RB-18, RB-19, API-16): solo da CONFERMATA, da hh:00:00 a hh:15:59. Prima dell'inizio 409
     * {@code CHECKIN_NON_ANCORA_APERTO}, da hh:16:00 409 {@code CHECKIN_SCADUTO}.
     */
    public void registraCheckIn(LocalDateTime ora) {
        richiediConfermata();
        Fascia fascia = fascia();
        if (!fascia.iniziata(ora)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.CHECKIN_NON_ANCORA_APERTO);
        }
        if (!fascia.checkInValido(ora)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.CHECKIN_SCADUTO);
        }
        stato = StatoPrenotazione.UTILIZZATA;
        checkInIl = ora;
    }

    /** Da CONFERMATA a MANCATA_PRESENTAZIONE. Il job non la usa (C-11: un solo UPDATE): resta per l'uso su una riga. */
    public void chiudiPerMancataPresentazione() {
        richiediConfermata();
        stato = StatoPrenotazione.MANCATA_PRESENTAZIONE;
    }

    private void richiediConfermata() {
        if (stato != StatoPrenotazione.CONFERMATA) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.PRENOTAZIONE_NON_CONFERMATA,
                    "La prenotazione non è più confermata (stato attuale: " + stato + ").");
        }
    }
}
