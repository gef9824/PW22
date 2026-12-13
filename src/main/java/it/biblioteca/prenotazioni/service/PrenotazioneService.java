package it.biblioteca.prenotazioni.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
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
 * Prenotazioni degli spazi.
 *
 * <p>I blocchi si prendono prima di ogni altra lettura e sempre nello stesso ordine: utente e poi risorsa per
 * prenotare, la sola prenotazione per annullare e per il check-in. Il job di chiusura blocca una riga alla volta,
 * come annullamento e check-in, per non andare in deadlock con loro. L'indice {@code uq_prenotazione_slot} resta
 * l'ultima difesa contro le prenotazioni doppie. L'ora si legge una volta per richiesta dal {@link Clock}.
 */
@Service
public class PrenotazioneService {

    private static final Logger LOG = LoggerFactory.getLogger(PrenotazioneService.class);

    /** Massimo di prenotazioni non annullate nello stesso giorno. */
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
     * Ordine dei controlli: fascia valida, fascia non iniziata, dentro i 7 giorni;
     * poi, con l'utente e la risorsa bloccati: risorsa esistente (404) e attiva, tessera valida, meno di 4
     * prenotazioni non annullate nel giorno, risorsa non occupata.
     */
    @Transactional
    public PrenotazioneDto prenota(Integer utenteId, PrenotazioneRichiesta richiesta) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Fascia fascia = Fascia.di(richiesta.inizioFascia());
        if (fascia.iniziata(ora)) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.FASCIA_GIA_INIZIATA);
        }
        if (fascia.oltreFinestra(ora.toLocalDate())) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.FASCIA_OLTRE_FINESTRA);
        }

        utenteService.bloccaRiga(utenteId);
        Risorsa risorsa = risorse.findByIdForUpdate(richiesta.risorsaId().shortValue())
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.RISORSA_NON_TROVATA));
        if (!risorsa.isAttiva()) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.RISORSA_NON_ATTIVA);
        }
        tesseraService.verificaValida(utenteId, ora.toLocalDate());

        LocalDate giorno = fascia.inizio().toLocalDate();
        if (prenotazioni.contaNelGiorno(utenteId, giorno.atStartOfDay(), giorno.plusDays(1).atStartOfDay())
                >= MAX_PRENOTAZIONI_GIORNO) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.LIMITE_PRENOTAZIONI_GIORNO);
        }
        if (prenotazioni.esisteOccupante(risorsa.getId(), fascia.inizio())) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.RISORSA_GIA_PRENOTATA);
        }

        Prenotazione prenotazione = prenotazioni.saveAndFlush(
                new Prenotazione(utenteService.riferimento(utenteId), risorsa, fascia, ora));
        return PrenotazioneDto.da(prenotazione, ora, false);
    }

    /** Le prenotazioni dell'utente (quello del token) da {@code da} (predefinita oggi) ad {@code a}. */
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
     * Le prenotazioni di un giorno per il check-in, con l'utente; per fascia e codice della risorsa. Predefinito:
     * solo le confermate.
     */
    @Transactional(readOnly = true)
    public Pagina<PrenotazioneDto> elenca(LocalDate data, Integer spazioId, Integer utenteId, StatoPrenotazione stato,
            int pagina, int dimensione) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Byte spazio = spazioId == null ? null : SpazioService.idSpazio(spazioId);
        if (spazioId != null && spazio == null) {
            return Pagina.da(Page.empty(PageRequest.of(pagina, dimensione)), List.<PrenotazioneDto>of());
        }
        var risultato = prenotazioni.findDelGiorno(data.atStartOfDay(), data.plusDays(1).atStartOfDay(),
                stati(stato, StatoPrenotazione.CONFERMATA), spazio, utenteId, PageRequest.of(pagina, dimensione));
        return Pagina.da(risultato, p -> PrenotazioneDto.da(p, ora, true));
    }

    /**
     * La riga della prenotazione è la prima lettura (404); poi: della persona che chiede (403),
     * tessera valida, stato confermato, fino a 2 ore prima, al minuto.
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
     * La riga è bloccata per prima: il job di chiusura non può toccare la stessa prenotazione nello stesso
     * istante (vince il check-in accettato prima di hh:16:00). Stato confermato, poi da hh:00:00 a hh:15:59.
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
     * Porta a MANCATA_PRESENTAZIONE le confermate iniziate da 16 minuti o più e restituisce quante ne ha chiuse.
     * Non è transazionale: ogni riga si chiude in una transazione breve, con lo stesso blocco di annullamento e
     * check-in, e se nel frattempo è cambiata resta com'è. Un errore su una riga non ferma le altre: si riprova al
     * giro seguente.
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
