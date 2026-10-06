package it.biblioteca.prestiti.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.catalogo.entity.Copia;
import it.biblioteca.catalogo.service.CopiaService;
import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.prestiti.dto.PrestitoDto;
import it.biblioteca.prestiti.dto.PrestitoPersonaleDto;
import it.biblioteca.prestiti.dto.PrestitoRichiesta;
import it.biblioteca.prestiti.dto.RestituzioneRichiesta;
import it.biblioteca.prestiti.dto.StatoPrestiti;
import it.biblioteca.prestiti.dto.StatoPrestitiPersonali;
import it.biblioteca.prestiti.entity.Prestito;
import it.biblioteca.prestiti.repository.PrestitoRepository;
import it.biblioteca.tesseramento.service.TesseraService;
import it.biblioteca.tesseramento.service.UtenteService;

/**
 * Prestiti e restituzioni (UC-03, UC-04, UC-05, UC-06).
 *
 * <p><b>Ordine dei blocchi (C-05).</b> Ogni metodo che scrive prende i blocchi come prima cosa e sempre nello stesso
 * ordine: riga dell'utente, poi riga della copia, poi riga del prestito. Un solo ordine evita i blocchi reciproci e
 * serializza le richieste che toccano lo stesso utente (tetto di RB-08) o la stessa copia (RB-07, prestito contro
 * ritiro). Le letture successive vedono quindi quanto gia' confermato dalle richieste precedenti, anche con
 * l'isolamento REPEATABLE READ. L'indice {@code uq_prestito_copia_aperto} resta come ultima difesa.
 */
@Service
public class PrestitoService {

    /** RB-08: massimo di prestiti aperti per utente. */
    public static final int MAX_PRESTITI_APERTI = 5;

    private final PrestitoRepository prestiti;
    private final UtenteService utenteService;
    private final TesseraService tesseraService;
    private final CopiaService copiaService;
    private final Clock clock;

    public PrestitoService(PrestitoRepository prestiti, UtenteService utenteService, TesseraService tesseraService,
            CopiaService copiaService, Clock clock) {
        this.prestiti = prestiti;
        this.utenteService = utenteService;
        this.tesseraService = tesseraService;
        this.copiaService = copiaService;
        this.clock = clock;
    }

    /**
     * EP-32, SD-1. Ordine dei controlli (UC-03, flusso 2): utente (404), tessera valida, nessun ritardo oltre 15 giorni,
     * meno di 5 prestiti aperti, copia esistente (404), non ritirata, non gia' in prestito. La tessera e' controllata
     * solo da {@code TesseraService.verificaValida}; il ritardo e il conteggio sono le query di {@code UtenteService}.
     */
    @Transactional
    public PrestitoDto registra(PrestitoRichiesta richiesta) {
        LocalDate oggi = LocalDate.now(clock);
        Integer utenteId = richiesta.utenteId();

        utenteService.bloccaRiga(utenteId);                                          // 1. prima lettura: riga dell'utente
        Optional<Copia> copia = copiaService.bloccaPerCodice(richiesta.codiceInventario()); // 2. subito dopo: riga della copia
        utenteService.verificaUtente(utenteId);                                      // l'utente ha il ruolo UTENTE

        tesseraService.verificaValida(utenteId, oggi);                               // RB-04
        if (utenteService.bloccatoPerRitardo(utenteId, oggi)) {                      // RB-10
            throw new RegolaDiBusinessViolataException(CodiceErrore.UTENTE_BLOCCATO_PER_RITARDO);
        }
        if (utenteService.prestitiAperti(utenteId) >= MAX_PRESTITI_APERTI) {         // RB-08
            throw new RegolaDiBusinessViolataException(CodiceErrore.LIMITE_PRESTITI_RAGGIUNTO);
        }
        Copia daPrestare = copia.orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.COPIA_NON_TROVATA));
        if (daPrestare.isRitirata()) {                                               // RB-06
            throw new RegolaDiBusinessViolataException(CodiceErrore.COPIA_RITIRATA);
        }
        if (prestiti.existsByCopiaIdAndDataRestituzioneIsNull(daPrestare.getId())) { // RB-07
            throw new RegolaDiBusinessViolataException(CodiceErrore.COPIA_GIA_IN_PRESTITO);
        }

        Prestito prestito = prestiti.saveAndFlush(new Prestito(utenteService.riferimento(utenteId), daPrestare, oggi));
        return PrestitoDto.da(prestito, oggi);
    }

    /** EP-33, SD-2 passo 1: 404 copia inesistente, 404 nessun prestito aperto. */
    @Transactional(readOnly = true)
    public PrestitoDto prestitoAperto(String codiceInventario) {
        LocalDate oggi = LocalDate.now(clock);
        Integer copiaId = copiaService.trovaPerCodice(codiceInventario).id();
        Prestito prestito = prestiti.findApertoConDettagli(copiaId)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.PRESTITO_APERTO_NON_TROVATO));
        return PrestitoDto.da(prestito, oggi);
    }

    /**
     * EP-34, SD-2. Sempre consentita, anche con la tessera scaduta o l'utente bloccato (RB-11): nessun controllo su
     * tessera e ritardo. Blocchi: copia, poi prestito aperto (409 se non c'e': richiesta ripetuta o concorrente). Con
     * {@code ritiraCopia} il ritiro avviene nella stessa transazione e dopo la chiusura del prestito (C-09).
     */
    @Transactional
    public PrestitoDto restituisci(RestituzioneRichiesta richiesta) {
        LocalDate oggi = LocalDate.now(clock);
        Copia copia = copiaService.bloccaPerCodice(richiesta.codiceInventario())
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.COPIA_NON_TROVATA));
        Prestito prestito = prestiti.findApertoByCopiaIdForUpdate(copia.getId())
                .orElseThrow(() -> new RegolaDiBusinessViolataException(CodiceErrore.NESSUN_PRESTITO_APERTO));
        prestito.chiudi(oggi);
        prestiti.flush();
        if (richiesta.ritira() && !copia.isRitirata()) {
            copiaService.ritira(copia.getId());
        }
        return PrestitoDto.da(prestito, oggi);
    }

    /** EP-35: prestiti aperti o in ritardo, di tutti o di un utente, per scadenza crescente. */
    @Transactional(readOnly = true)
    public Pagina<PrestitoDto> elenca(StatoPrestiti stato, Integer utenteId, int pagina, int dimensione) {
        LocalDate oggi = LocalDate.now(clock);
        var risultato = prestiti.findAperti(stato == StatoPrestiti.IN_RITARDO, oggi, utenteId,
                PageRequest.of(pagina, dimensione));
        return Pagina.da(risultato, p -> PrestitoDto.da(p, oggi));
    }

    /** EP-36: i prestiti dell'utente (quello del token) in corso o conclusi. Nessun controllo sulla tessera. */
    @Transactional(readOnly = true)
    public Pagina<PrestitoPersonaleDto> iMiei(Integer utenteId, StatoPrestitiPersonali stato, int pagina, int dimensione) {
        LocalDate oggi = LocalDate.now(clock);
        PageRequest richiesta = PageRequest.of(pagina, dimensione);
        var risultato = stato == StatoPrestitiPersonali.CONCLUSI ? prestiti.findConclusiDi(utenteId, richiesta)
                : prestiti.findInCorsoDi(utenteId, richiesta);
        return Pagina.da(risultato, p -> PrestitoPersonaleDto.da(p, oggi));
    }
}
