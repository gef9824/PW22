package it.biblioteca.tesseramento.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.tesseramento.dto.TesseraDto;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.StatoTessera;
import it.biblioteca.tesseramento.entity.Tessera;
import it.biblioteca.tesseramento.entity.Utente;
import it.biblioteca.tesseramento.repository.TesseraRepository;

/**
 * Attivazione, rinnovo e controllo della tessera (UC-14, UC-15). {@link #verificaValida} e' l'unico punto in cui i
 * moduli di processo controllano la tessera (2.1, §2.1.7); legge sempre il database.
 */
@Service
public class TesseraService {

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final TesseraRepository tessere;
    private final UtenteService utenteService;
    private final Clock clock;

    public TesseraService(TesseraRepository tessere, UtenteService utenteService, Clock clock) {
        this.tessere = tessere;
        this.utenteService = utenteService;
        this.clock = clock;
    }

    /**
     * EP-10: IN_ATTESA diventa ATTIVA; un utente senza tessera (personale con ruolo UTENTE, A-06) la riceve gia'
     * attiva. 404 se l'utente non esiste, 409 {@code TESSERA_GIA_ATTIVA}. Riga dell'utente bloccata per prima.
     */
    @Transactional
    public TesseraDto attiva(Integer utenteId) {
        LocalDate oggi = LocalDate.now(clock);
        LocalDateTime ora = LocalDateTime.now(clock);
        Utente utente = utenteBloccato(utenteId);
        Tessera tessera = tessere.findByUtenteId(utenteId).orElseGet(() -> new Tessera(utente, ora));
        tessera.attiva(oggi);
        return TesseraDto.da(tessere.saveAndFlush(tessera), oggi);
    }

    /**
     * EP-11 (C-07): scaduta, riparte da oggi; ancora valida, i giorni residui si sommano. 404 se l'utente non esiste,
     * 409 {@code RINNOVO_NON_CONSENTITO} se la tessera e' in attesa o assente.
     */
    @Transactional
    public TesseraDto rinnova(Integer utenteId) {
        LocalDate oggi = LocalDate.now(clock);
        utenteBloccato(utenteId);
        Tessera tessera = tessere.findByUtenteId(utenteId)
                .orElseThrow(() -> new RegolaDiBusinessViolataException(CodiceErrore.RINNOVO_NON_CONSENTITO));
        tessera.rinnova(oggi);
        return TesseraDto.da(tessere.saveAndFlush(tessera), oggi);
    }

    /**
     * Unico controllo della tessera per prestiti e prenotazioni (RB-04, D-10): 409 {@code TESSERA_NON_VALIDA} con un
     * messaggio che distingue assente, in attesa e scaduta. {@code oggi} e' il valore letto dal chiamante.
     */
    @Transactional(readOnly = true)
    public void verificaValida(Integer utenteId, LocalDate oggi) {
        Optional<Tessera> tessera = tessere.findByUtenteId(utenteId);
        if (tessera.isEmpty()) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.TESSERA_NON_VALIDA, "Tessera assente.");
        }
        Tessera t = tessera.get();
        if (t.getStato() == StatoTessera.IN_ATTESA) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.TESSERA_NON_VALIDA,
                    "Tessera in attesa di attivazione.");
        }
        if (!t.valida(oggi)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.TESSERA_NON_VALIDA,
                    "Tessera scaduta il " + DATA.format(t.scadenza()) + ".");
        }
    }

    /** Situazione della tessera di un utente (Q-02), anche ASSENTE. */
    @Transactional(readOnly = true)
    public TesseraDto situazione(Integer utenteId, LocalDate oggi) {
        return TesseraDto.da(tessere.findByUtenteId(utenteId), oggi);
    }

    private Utente utenteBloccato(Integer utenteId) {
        Utente utente = utenteService.caricaPerAggiornamento(utenteId);
        if (!utente.haRuolo(NomeRuolo.UTENTE)) {
            throw new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO);
        }
        return utente;
    }
}
