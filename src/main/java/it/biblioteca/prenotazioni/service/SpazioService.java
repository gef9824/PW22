package it.biblioteca.prenotazioni.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.prenotazioni.dto.ChiusuraRisorsaDto;
import it.biblioteca.prenotazioni.dto.RinominaSpazioRichiesta;
import it.biblioteca.prenotazioni.dto.RisorsaDto;
import it.biblioteca.prenotazioni.dto.RisorsaRichiesta;
import it.biblioteca.prenotazioni.dto.SpazioDto;
import it.biblioteca.prenotazioni.dto.SpazioRichiesta;
import it.biblioteca.prenotazioni.entity.Risorsa;
import it.biblioteca.prenotazioni.entity.Spazio;
import it.biblioteca.prenotazioni.repository.PrenotazioneRepository;
import it.biblioteca.prenotazioni.repository.RisorsaRepository;
import it.biblioteca.prenotazioni.repository.SpazioRepository;

/** Spazi e risorse (UC-07, UC-12): elenco pubblico e configurazione dell'amministratore (RB-12, RF-SAL-06). */
@Service
public class SpazioService {

    /** Gli identificativi di spazio sono {@code TINYINT}: in Java si usano fino a 127. */
    private static final int ID_SPAZIO_MASSIMO = Byte.MAX_VALUE;
    private static final int ID_RISORSA_MASSIMO = Short.MAX_VALUE;

    private final SpazioRepository spazi;
    private final RisorsaRepository risorse;
    private final PrenotazioneRepository prenotazioni;
    private final Clock clock;

    public SpazioService(SpazioRepository spazi, RisorsaRepository risorse, PrenotazioneRepository prenotazioni,
            Clock clock) {
        this.spazi = spazi;
        this.risorse = risorse;
        this.prenotazioni = prenotazioni;
        this.clock = clock;
    }

    /** Identificativo dello spazio, o null se fuori dall'intervallo (quindi inesistente). */
    static Byte idSpazio(Integer id) {
        return id == null || id < 1 || id > ID_SPAZIO_MASSIMO ? null : id.byteValue();
    }

    private static Short idRisorsa(Integer id) {
        return id == null || id < 1 || id > ID_RISORSA_MASSIMO ? null : id.shortValue();
    }

    // ------------------------------------------------------------------ EP-37

    /** Tutti gli spazi con le loro risorse (anche chiuse, con lo stato). */
    @Transactional(readOnly = true)
    public List<SpazioDto> elenca() {
        List<Spazio> elenco = spazi.findAllByOrderByIdAsc();
        Map<Byte, List<RisorsaDto>> perSpazio = new HashMap<>();
        if (!elenco.isEmpty()) {
            risorse.findBySpazioIdInOrderByCodiceAsc(elenco.stream().map(Spazio::getId).toList())
                    .forEach(r -> perSpazio.computeIfAbsent(r.getSpazio().getId(), k -> new ArrayList<>())
                            .add(RisorsaDto.da(r)));
        }
        return elenco.stream().map(s -> SpazioDto.da(s, perSpazio.getOrDefault(s.getId(), List.of()))).toList();
    }

    // ------------------------------------------------------------------ EP-45, EP-46

    /** EP-45: spazio senza risorse; 409 se il nome esiste gia' (senza distinguere maiuscole e accenti). */
    @Transactional
    public SpazioDto crea(SpazioRichiesta richiesta) {
        verificaNome(richiesta.nome(), null);
        Spazio spazio = spazi.saveAndFlush(new Spazio(richiesta.nome(), richiesta.tipo()));
        return SpazioDto.da(spazio, List.of());
    }

    /** EP-46: il tipo non si cambia. */
    @Transactional
    public SpazioDto rinomina(Integer id, RinominaSpazioRichiesta richiesta) {
        Spazio spazio = trovaSpazio(id);
        verificaNome(richiesta.nome(), spazio.getId());
        spazio.rinomina(richiesta.nome());
        spazi.flush();
        return SpazioDto.da(spazio, risorse.findBySpazioIdOrderByCodiceAsc(spazio.getId()).stream().map(RisorsaDto::da).toList());
    }

    // ------------------------------------------------------------------ EP-47, EP-48

    /** EP-47: 404 spazio, 409 codice gia' usato nello spazio, 409 capienza non coerente (RB-12). */
    @Transactional
    public RisorsaDto aggiungiRisorsa(Integer spazioId, RisorsaRichiesta richiesta) {
        Spazio spazio = trovaSpazio(spazioId);
        verificaCodice(spazio, richiesta.codice(), null);
        verificaCapienza(spazio, richiesta.capienza(), null);
        return RisorsaDto.da(risorse.saveAndFlush(new Risorsa(spazio, richiesta.codice(), richiesta.capienza())));
    }

    /** EP-48: la riga della risorsa e' bloccata (come nelle prenotazioni): le modifiche non si incrociano con una prenotazione in corso. */
    @Transactional
    public RisorsaDto modificaRisorsa(Integer id, RisorsaRichiesta richiesta) {
        Risorsa risorsa = bloccaRisorsa(id);
        verificaCodice(risorsa.getSpazio(), richiesta.codice(), risorsa.getId());
        verificaCapienza(risorsa.getSpazio(), richiesta.capienza(), risorsa.getId());
        risorsa.modifica(richiesta.codice(), richiesta.capienza());
        risorse.flush();
        return RisorsaDto.da(risorsa);
    }

    // ------------------------------------------------------------------ EP-49, EP-50

    /**
     * EP-49: chiude la risorsa (non e' piu' offerta ne' prenotabile). Le prenotazioni confermate gia' fatte restano valide:
     * la risposta ne indica il numero e la gestione e' manuale (API-15).
     */
    @Transactional
    public ChiusuraRisorsaDto disattiva(Integer id) {
        LocalDateTime ora = LocalDateTime.now(clock);
        Risorsa risorsa = bloccaRisorsa(id);
        risorsa.imposta(false);
        risorse.flush();
        return new ChiusuraRisorsaDto(RisorsaDto.da(risorsa), prenotazioni.contaConfermateDa(risorsa.getId(), ora));
    }

    /** EP-50. */
    @Transactional
    public RisorsaDto attiva(Integer id) {
        Risorsa risorsa = bloccaRisorsa(id);
        risorsa.imposta(true);
        risorse.flush();
        return RisorsaDto.da(risorsa);
    }

    // ------------------------------------------------------------------ interni

    private Spazio trovaSpazio(Integer id) {
        Byte chiave = idSpazio(id);
        return (chiave == null ? java.util.Optional.<Spazio>empty() : spazi.findById(chiave))
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.SPAZIO_NON_TROVATO));
    }

    private Risorsa bloccaRisorsa(Integer id) {
        Short chiave = idRisorsa(id);
        return (chiave == null ? java.util.Optional.<Risorsa>empty() : risorse.findByIdForUpdate(chiave))
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.RISORSA_NON_TROVATA));
    }

    private void verificaNome(String nome, Byte escludiId) {
        spazi.findByNome(nome).filter(s -> !s.getId().equals(escludiId)).ifPresent(s -> {
            throw new RegolaDiBusinessViolataException(CodiceErrore.SPAZIO_GIA_PRESENTE);
        });
    }

    private void verificaCodice(Spazio spazio, String codice, Short escludiId) {
        risorse.findBySpazioIdAndCodice(spazio.getId(), codice).filter(r -> !r.getId().equals(escludiId)).ifPresent(r -> {
            throw new RegolaDiBusinessViolataException(CodiceErrore.RISORSA_GIA_PRESENTE);
        });
    }

    /**
     * RB-12: nella sala lettura e nella sala studio si prenota un posto singolo (capienza 1); la sala per gruppi e' una
     * sola risorsa con la capienza della sala (almeno 2 persone).
     */
    private void verificaCapienza(Spazio spazio, int capienza, Short escludiId) {
        if (spazio.getTipo().postoSingolo()) {
            if (capienza != 1) {
                throw new RegolaDiBusinessViolataException(CodiceErrore.CAPIENZA_NON_COERENTE);
            }
            return;
        }
        if (capienza < 2) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.CAPIENZA_NON_COERENTE,
                    "La sala per gruppi si prenota per intero: la capienza è quella della sala (almeno 2 persone).");
        }
        boolean altre = risorse.findBySpazioIdOrderByCodiceAsc(spazio.getId()).stream()
                .anyMatch(r -> !r.getId().equals(escludiId));
        if (altre) {
            throw new RegolaDiBusinessViolataException(CodiceErrore.CAPIENZA_NON_COERENTE,
                    "La sala per gruppi è una sola risorsa con la capienza della sala.");
        }
    }
}
