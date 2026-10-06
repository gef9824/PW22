package it.biblioteca.prestiti.entity;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import it.biblioteca.catalogo.entity.Copia;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.tesseramento.entity.Utente;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Prestito di una copia a un utente. Le regole che dipendono solo dai suoi dati stanno qui (C-02); i metodi non
 * leggono l'orologio, ricevono {@code oggi} (C-03). Aperto = senza data di restituzione. Il blocco per ritardo non si
 * memorizza: si calcola e cessa da solo quando il prestito si chiude.
 */
@Entity
@Table(name = "prestito")
public class Prestito {

    /** RB-09: durata del prestito. Lo stesso valore dello script SQL della colonna generata {@code data_scadenza}. */
    public static final int DURATA_GIORNI = 30;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utente_id", nullable = false)
    private Utente utente;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "copia_id", nullable = false)
    private Copia copia;

    @Column(name = "data_inizio", nullable = false)
    private LocalDate dataInizio;

    /** Colonna generata (inizio + 30 giorni): sola lettura, riletta dopo l'inserimento (V-04, V-05). */
    @Generated(event = { EventType.INSERT, EventType.UPDATE })
    @Column(name = "data_scadenza", insertable = false, updatable = false)
    private LocalDate dataScadenza;

    @Column(name = "data_restituzione")
    private LocalDate dataRestituzione;

    protected Prestito() {
    }

    public Prestito(Utente utente, Copia copia, LocalDate dataInizio) {
        this.utente = utente;
        this.copia = copia;
        this.dataInizio = dataInizio;
    }

    public Integer getId() {
        return id;
    }

    public Utente getUtente() {
        return utente;
    }

    public Copia getCopia() {
        return copia;
    }

    public LocalDate getDataInizio() {
        return dataInizio;
    }

    /** Valore generato dal database; puo' mancare su un prestito appena creato e non ancora scritto. */
    public LocalDate getDataScadenza() {
        return dataScadenza;
    }

    public LocalDate getDataRestituzione() {
        return dataRestituzione;
    }

    /** Ultimo giorno utile (RB-09): inizio piu' 30 giorni. Si calcola qui perche' serve alle regole prima della scrittura. */
    public LocalDate scadenza() {
        return dataInizio.plusDays(DURATA_GIORNI);
    }

    public boolean aperto() {
        return dataRestituzione == null;
    }

    /** In ritardo: aperto e {@code oggi} dopo la scadenza (RB-09). Il giorno della scadenza non e' ancora ritardo. */
    public boolean inRitardo(LocalDate oggi) {
        return aperto() && oggi.isAfter(scadenza());
    }

    /** Giorni di ritardo se in ritardo, altrimenti 0. */
    public int giorniDiRitardo(LocalDate oggi) {
        return inRitardo(oggi) ? (int) ChronoUnit.DAYS.between(scadenza(), oggi) : 0;
    }

    /**
     * Blocca i nuovi prestiti dell'utente (RB-10): aperto e in ritardo da piu' di {@code giorniDiTolleranza} giorni,
     * cioe' dal giorno 16 se la tolleranza e' 15 (il giorno 15 no).
     */
    public boolean blocca(LocalDate oggi, int giorniDiTolleranza) {
        return giorniDiRitardo(oggi) > giorniDiTolleranza;
    }

    /** Restituzione (RB-11, sempre consentita): se e' gia' chiuso, 409 {@code NESSUN_PRESTITO_APERTO}. */
    public void chiudi(LocalDate oggi) {
        if (!aperto()) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.NESSUN_PRESTITO_APERTO);
        }
        dataRestituzione = oggi;
    }
}
