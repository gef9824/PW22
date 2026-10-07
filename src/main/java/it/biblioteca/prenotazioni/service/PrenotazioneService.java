package it.biblioteca.prenotazioni.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.comune.exception.AccessoRifiutatoException;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RichiestaNonValidaException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.prenotazioni.dto.PrenotazioneDto;
import it.biblioteca.prenotazioni.dto.PrenotazioneRichiesta;
import it.biblioteca.prenotazioni.entity.Fascia;
import it.biblioteca.prenotazioni.entity.Prenotazione;
import it.biblioteca.prenotazioni.entity.Risorsa;
import it.biblioteca.prenotazioni.entity.StatoPrenotazione;
import it.biblioteca.prenotazioni.repository.PrenotazioneRepository;
import it.biblioteca.prenotazioni.repository.RisorsaRepository;
import it.biblioteca.tesseramento.service.TesseraService;
import it.biblioteca.tesseramento.service.UtenteService;

/**
 * Prenotazioni degli spazi (UC-08, UC-09, UC-10, UC-11).
 *
 * <p><b>Ordine dei blocchi (C-05).</b> Prima di ogni lettura non bloccante la transazione prende i blocchi, sempre
 * nello stesso ordine: <i>utente</i>, poi <i>risorsa</i> (prenotare); <i>prenotazione</i> (annullare e registrare il
 * check-in). Annullamento e check-in non bloccano l'utente, quindi non c'e' nessun ciclo con la prenotazione. Il job di
 * chiusura legge gli identificativi senza blocchi e poi, riga per riga, prende lo stesso blocco di prenotazione di
 * annullamento e check-in (vedi {@link #chiudiScadute()}): un unico {@code UPDATE} su piu' righe andava in deadlock con
 * il check-in perche' bloccava l'indice secondario prima della chiave primaria. L'indice {@code uq_prenotazione_slot}
 * resta l'ultima difesa di RB-16.
 *
 * <p>Il tempo si legge una volta per richiesta dal {@link Clock} iniettato (C-03) e si passa a {@link Fascia} e al dominio.
 */
@Service
public class PrenotazioneService {

    private static final Logger LOG = LoggerFactory.getLogger(PrenotazioneService.class);

    /** RB-15: massimo di prenotazioni non annullate nello stesso giorno. */
    public static final int MAX_PRENOTAZIONI_GIORNO = 4;

    private final PrenotazioneRepository prenotazioni;
    private final RisorsaRepository risorse;
    private final UtenteService utenteService;
    private final TesseraService tesseraService;
    private final Clock clock;
    private final TransactionTemplate transazione;

    public PrenotazioneService(PrenotazioneRepository prenotazioni, RisorsaRepository risorse,
            UtenteService utenteService, TesseraService tesseraService, Clock clock,
            PlatformTransactionManager gestoreTransazioni) {
        this.prenotazioni = prenotazioni;
        this.risorse = risorse;
        this.utenteService = utenteService;
        this.tesseraService = tesseraService;
        this.clock = clock;
        this.transazione = new TransactionTemplate(gestoreTransazioni);
    }

    /**
     * EP-40, SD-3. Ordine dei controlli: fascia valida (RB-13), fascia non iniziata (RB-14), dentro i 7 giorni (RB-14);
     * poi, con l'utente e la risorsa bloccati: risorsa esistente (404) e attiva, tessera valida (RB-04), meno di 4
     * prenotazioni non annullate nel giorno (RB-15, M-05), risorsa non occupata (RB-16).
     */
    @Transactional
    public PrenotazioneDto prenota(Integer utenteId, PrenotazioneRichiesta richiesta) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Fascia fascia = Fascia.di(richiesta.inizioFascia());                                  // 3
        if (fascia.iniziata(ora)) {                                                           // 4
            throw new RegolaDiBusinessViolataException(CodiceErrore.FASCIA_GIA_INIZIATA);
        }
        if (fascia.oltreFinestra(ora.toLocalDate())) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.FASCIA_OLTRE_FINESTRA);
        }

        utenteService.bloccaRiga(utenteId);                                                   // 5: prima lettura
        Risorsa risorsa = risorse.findByIdForUpdate(richiesta.risorsaId().shortValue())       // 6: subito dopo, la risorsa
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.RISORSA_NON_TROVATA));
        if (!risorsa.isAttiva()) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.RISORSA_NON_ATTIVA);
        }
        tesseraService.verificaValida(utenteId, ora.toLocalDate());                           // 7

        LocalDate giorno = fascia.inizio().toLocalDate();                                     // 8: giorno della fascia
        if (prenotazioni.contaNelGiorno(utenteId, giorno.atStartOfDay(), giorno.plusDays(1).atStartOfDay())
                >= MAX_PRENOTAZIONI_GIORNO) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.LIMITE_PRENOTAZIONI_GIORNO);
        }
        if (prenotazioni.esisteOccupante(risorsa.getId(), fascia.inizio())) {                 // 9
            throw new RegolaDiBusinessViolataException(CodiceErrore.RISORSA_GIA_PRENOTATA);
        }

        Prenotazione prenotazione = prenotazioni.saveAndFlush(                                // 10
                new Prenotazione(utenteService.riferimento(utenteId), risorsa, fascia, ora));
        return PrenotazioneDto.da(prenotazione, ora, false);
    }

    /** EP-41: le prenotazioni dell'utente (quello del token) da {@code da} (predefinita oggi) ad {@code a}. */
    @Transactional(readOnly = true)
    public Pagina<PrenotazioneDto> lePrenotazioniDi(Integer utenteId, LocalDate da, LocalDate a, StatoPrenotazione stato,
            int pagina, int dimensione) {
        LocalDateTime ora = LocalDateTime.now(clock);
        LocalDate dal = da == null ? ora.toLocalDate() : da;
        if (a != null && a.isBefore(dal)) {
            throw new RichiestaNonValidaException("a", "La data finale non può precedere quella iniziale.");
        }
        LocalDateTime fine = (a == null ? dal.plusYears(100) : a.plusDays(1)).atStartOfDay();
        var risultato = prenotazioni.findDiUtente(utenteId, dal.atStartOfDay(), fine, stati(stato, null),
                PageRequest.of(pagina, dimensione));
        return Pagina.da(risultato, p -> PrenotazioneDto.da(p, ora, false));
    }

    /**
     * EP-43: le prenotazioni di un giorno per il check-in, con l'utente; per fascia e codice della risorsa. Predefinito:
     * solo le confermate.
     */
    @Transactional(readOnly = true)
    public Pagina<PrenotazioneDto> elenca(LocalDate data, Integer spazioId, Integer utenteId, StatoPrenotazione stato,
            int pagina, int dimensione) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Byte spazio = spazioId == null ? null : SpazioService.idSpazio(spazioId);
        if (spazioId != null && spazio == null) {
            return Pagina.da(org.springframework.data.domain.Page.empty(PageRequest.of(pagina, dimensione)), List.<PrenotazioneDto>of());
        }
        var risultato = prenotazioni.findDelGiorno(data.atStartOfDay(), data.plusDays(1).atStartOfDay(),
                stati(stato, StatoPrenotazione.CONFERMATA), spazio, utenteId, PageRequest.of(pagina, dimensione));
        return Pagina.da(risultato, p -> PrenotazioneDto.da(p, ora, true));
    }

    /**
     * EP-42, SD-4. La riga della prenotazione e' la prima lettura (404); poi: della persona che chiede (403, C-12),
     * tessera valida (C-08), stato confermato, fino a 2 ore prima, al minuto (RB-17).
     */
    @Transactional
    public PrenotazioneDto annulla(Integer utenteId, Integer prenotazioneId) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Prenotazione prenotazione = prenotazioni.findByIdForUpdate(prenotazioneId)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.PRENOTAZIONE_NON_TROVATA));
        if (!prenotazione.getUtente().getId().equals(utenteId)) {
            throw new AccessoRifiutatoException(CodiceErrore.ACCESSO_NEGATO);
        }
        tesseraService.verificaValida(utenteId, ora.toLocalDate());
        prenotazione.annulla(ora);
        prenotazioni.flush();
        return PrenotazioneDto.da(prenotazione, ora, false);
    }

    /**
     * EP-44, SD-4. La riga e' bloccata per prima: il job di chiusura non puo' toccare la stessa prenotazione nello stesso
     * istante (vince il check-in accettato prima di hh:16:00, C-11). Stato confermato, poi da hh:00:00 a hh:15:59.
     */
    @Transactional
    public PrenotazioneDto registraCheckIn(Integer prenotazioneId) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Prenotazione prenotazione = prenotazioni.findByIdForUpdate(prenotazioneId)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.PRENOTAZIONE_NON_TROVATA));
        prenotazione.registraCheckIn(ora);
        prenotazioni.flush();
        return PrenotazioneDto.da(prenotazione, ora, false);
    }

    /**
     * SD-5, Q-11, C-11: porta a MANCATA_PRESENTAZIONE le prenotazioni confermate la cui fascia e' cominciata da 16 minuti o
     * piu'. Legge gli identificativi senza bloccare nulla e poi chiude ogni prenotazione in una transazione sua, breve:
     * prende il blocco della riga come fanno annullamento e check-in (C-05) e ne ricontrolla lo stato, quindi non c'e'
     * ordine invertito con loro (un solo UPDATE su piu' righe scorreva l'indice prima della chiave primaria e andava in
     * deadlock con un check-in). Idempotente: una seconda esecuzione non trova piu' righe, e se una riga e' cambiata nel
     * frattempo (check-in o annullamento) la lascia com'e'. Un errore su una riga non ferma le altre: la riga resta
     * confermata e si riprova al giro seguente, perche' il criterio dipende solo dall'orologio. Restituisce quante ne ha
     * chiuse. Non e' transazionale: ogni riga ha la sua transazione (C-06).
     */
    public int chiudiScadute() {
        LocalDateTime limite = Fascia.limiteOccupazione(LocalDateTime.now(clock));
        int chiuse = 0;
        for (Integer id : prenotazioni.idConfermateScadute(limite)) {
            try {
                Boolean chiusa = transazione.execute(stato -> chiudiSeScaduta(id, limite));
                if (Boolean.TRUE.equals(chiusa)) {
                    chiuse++;
                }
            } catch (RuntimeException e) {
                LOG.warn("Chiusura della prenotazione {} non riuscita, si riprova al giro seguente: {}", id, e.toString());
            }
        }
        return chiuse;
    }

    private boolean chiudiSeScaduta(Integer id, LocalDateTime limite) {
        return prenotazioni.findByIdForUpdate(id)
                .filter(p -> p.getStato() == StatoPrenotazione.CONFERMATA && !p.getInizioFascia().isAfter(limite))
                .map(p -> {
                    p.chiudiPerMancataPresentazione();
                    prenotazioni.flush();
                    return true;
                }).orElse(false);
    }

    private static List<StatoPrenotazione> stati(StatoPrenotazione stato, StatoPrenotazione predefinito) {
        if (stato != null) {
            return List.of(stato);
        }
        return predefinito != null ? List.of(predefinito) : List.of(StatoPrenotazione.values());
    }
}
