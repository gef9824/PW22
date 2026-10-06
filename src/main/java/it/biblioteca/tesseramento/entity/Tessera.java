package it.biblioteca.tesseramento.entity;

import java.time.LocalDate;
import java.time.LocalDateTime;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Tessera: una per utente al massimo (uq_tessera_utente). Le regole che dipendono solo dai suoi dati stanno qui
 * (C-02); i metodi non leggono l'orologio, ricevono {@code oggi} (C-03).
 */
@Entity
@Table(name = "tessera")
public class Tessera {

    /** Durata del periodo di validita' (RB-04). Lo stesso valore dello script SQL della colonna generata. */
    static final int MESI_DI_VALIDITA = 12;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "utente_id", nullable = false)
    private Utente utente;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatoTessera stato = StatoTessera.IN_ATTESA;

    @Column(name = "data_prima_attivazione")
    private LocalDate dataPrimaAttivazione;

    @Column(name = "data_inizio_validita")
    private LocalDate dataInizioValidita;

    /** Colonna generata dal database (inizio + 12 mesi): sola lettura, riletta dopo ogni scrittura (V-04, V-05). */
    @Generated(event = { EventType.INSERT, EventType.UPDATE })
    @Column(name = "data_scadenza", insertable = false, updatable = false)
    private LocalDate dataScadenza;

    @Column(name = "creata_il", nullable = false)
    private LocalDateTime creataIl;

    protected Tessera() {
    }

    /** Nuova tessera in attesa (RB-01). */
    public Tessera(Utente utente, LocalDateTime creataIl) {
        this.utente = utente;
        this.creataIl = creataIl;
    }

    public Integer getId() {
        return id;
    }

    public Utente getUtente() {
        return utente;
    }

    public StatoTessera getStato() {
        return stato;
    }

    public LocalDate getDataPrimaAttivazione() {
        return dataPrimaAttivazione;
    }

    public LocalDate getDataInizioValidita() {
        return dataInizioValidita;
    }

    /** Valore generato dal database: puo' essere null su una tessera appena modificata e non ancora scritta. */
    public LocalDate getDataScadenza() {
        return dataScadenza;
    }

    public LocalDateTime getCreataIl() {
        return creataIl;
    }

    /**
     * Ultimo giorno di validita' (incluso), calcolato come la colonna generata: inizio piu' 12 mesi (M-10).
     * Null per una tessera in attesa. Si calcola in Java perche' serve alle regole prima della scrittura.
     */
    public LocalDate scadenza() {
        return dataInizioValidita == null ? null : dataInizioValidita.plusMonths(MESI_DI_VALIDITA);
    }

    /** Valida: stato ATTIVA e {@code oggi <= scadenza} (Q-01, M-10). */
    public boolean valida(LocalDate oggi) {
        return stato == StatoTessera.ATTIVA && !oggi.isAfter(scadenza());
    }

    /** Scaduta: stato ATTIVA e {@code oggi > scadenza}. */
    public boolean scaduta(LocalDate oggi) {
        return stato == StatoTessera.ATTIVA && oggi.isAfter(scadenza());
    }

    /** IN_ATTESA, VALIDA o SCADUTA (Q-02); ASSENTE lo decide il servizio quando la tessera non esiste. */
    public SituazioneTessera situazione(LocalDate oggi) {
        if (stato == StatoTessera.IN_ATTESA) {
            return SituazioneTessera.IN_ATTESA;
        }
        return valida(oggi) ? SituazioneTessera.VALIDA : SituazioneTessera.SCADUTA;
    }

    /** Attivazione: solo da IN_ATTESA (RB-01, RB-04). Da ATTIVA: 409 {@code TESSERA_GIA_ATTIVA}. */
    public void attiva(LocalDate oggi) {
        if (stato == StatoTessera.ATTIVA) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.TESSERA_GIA_ATTIVA);
        }
        stato = StatoTessera.ATTIVA;
        dataPrimaAttivazione = oggi;
        dataInizioValidita = oggi;
    }

    /**
     * Rinnovo (C-07, API-17): solo da ATTIVA. Scaduta: il nuovo periodo parte da {@code oggi}; ancora valida: parte
     * dalla scadenza corrente, quindi i giorni residui si sommano (nessun tetto). La prima attivazione non cambia.
     */
    public void rinnova(LocalDate oggi) {
        if (stato != StatoTessera.ATTIVA) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.RINNOVO_NON_CONSENTITO);
        }
        dataInizioValidita = scaduta(oggi) ? oggi : scadenza();
    }
}
