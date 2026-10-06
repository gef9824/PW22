package it.biblioteca.tesseramento.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.tesseramento.dto.DatiAnagraficiRichiesta;
import it.biblioteca.tesseramento.dto.PreiscrizioneRichiesta;
import it.biblioteca.tesseramento.dto.PreiscrizioneRisposta;
import it.biblioteca.tesseramento.dto.ProfiloDto;
import it.biblioteca.tesseramento.dto.ProfiloRichiesta;
import it.biblioteca.tesseramento.dto.RegistrazioneRisposta;
import it.biblioteca.tesseramento.dto.TesseraDto;
import it.biblioteca.tesseramento.dto.UtenteDto;
import it.biblioteca.tesseramento.dto.UtenteRicercaDto;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Ruolo;
import it.biblioteca.tesseramento.entity.Tessera;
import it.biblioteca.tesseramento.entity.Utente;
import it.biblioteca.tesseramento.repository.RuoloRepository;
import it.biblioteca.tesseramento.repository.TesseraRepository;
import it.biblioteca.tesseramento.repository.UtenteRepository;

/**
 * Utenti, preiscrizione, registrazione allo sportello, ricerca, profilo (UC-13, UC-14, UC-16, UC-17). Con
 * {@link TesseraService} e {@link AccountPersonaleService} forma il modulo tesseramento.
 */
@Service
public class UtenteService {

    /** RB-10: un prestito in ritardo da piu' di questi giorni blocca i nuovi prestiti. */
    public static final int GIORNI_RITARDO_BLOCCO = 15;

    private static final Pattern CODICE_FISCALE = Pattern.compile("[A-Za-z0-9]{16}");

    private final UtenteRepository utenti;
    private final TesseraRepository tessere;
    private final RuoloRepository ruoli;
    private final PasswordEncoder passwordEncoder;
    private final GeneratorePassword generatorePassword;
    private final Clock clock;

    public UtenteService(UtenteRepository utenti, TesseraRepository tessere, RuoloRepository ruoli,
            PasswordEncoder passwordEncoder, GeneratorePassword generatorePassword, Clock clock) {
        this.utenti = utenti;
        this.tessere = tessere;
        this.ruoli = ruoli;
        this.passwordEncoder = passwordEncoder;
        this.generatorePassword = generatorePassword;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ scritture

    /** UC-13, RB-01: account con ruolo UTENTE e tessera in attesa. 409 se codice fiscale o email sono gia' registrati. */
    @Transactional
    public PreiscrizioneRisposta preiscrivi(PreiscrizioneRichiesta richiesta) {
        LocalDate oggi = LocalDate.now(clock);
        LocalDateTime ora = LocalDateTime.now(clock);
        Utente utente = creaUtente(richiesta.nome(), richiesta.cognome(), richiesta.dataNascita(),
                richiesta.codiceFiscale(), richiesta.email(), passwordEncoder.encode(richiesta.password()), false,
                Set.of(NomeRuolo.UTENTE), ora);
        Tessera tessera = tessere.saveAndFlush(new Tessera(utente, ora));
        return new PreiscrizioneRisposta(utente.getId(), TesseraDto.da(tessera, oggi));
    }

    /**
     * UC-14, RB-02: registra l'utente allo sportello con la tessera gia' attiva e una password provvisoria da
     * cambiare al primo accesso (A-04). La password compare solo nella risposta (API-13).
     */
    @Transactional
    public RegistrazioneRisposta registraAlloSportello(DatiAnagraficiRichiesta dati) {
        LocalDate oggi = LocalDate.now(clock);
        LocalDateTime ora = LocalDateTime.now(clock);
        String passwordProvvisoria = generatorePassword.genera();
        Utente utente = creaUtente(dati.nome(), dati.cognome(), dati.dataNascita(), dati.codiceFiscale(),
                dati.email(), passwordEncoder.encode(passwordProvvisoria), true, Set.of(NomeRuolo.UTENTE), ora);
        Tessera tessera = new Tessera(utente, ora);
        tessera.attiva(oggi);
        tessera = tessere.saveAndFlush(tessera);
        return new RegistrazioneRisposta(UtenteDto.da(utente, TesseraDto.da(tessera, oggi), 0, false),
                passwordProvvisoria);
    }

    /**
     * Crea un account verificando prima RB-03 (codice fiscale, poi email; la garanzia finale sono gli UNIQUE).
     * Usato anche da {@link AccountPersonaleService#crea}.
     */
    @Transactional
    public Utente creaUtente(String nome, String cognome, LocalDate dataNascita, String codiceFiscale, String email,
            String passwordHash, boolean cambioPasswordRichiesto, Set<NomeRuolo> nomiRuoli, LocalDateTime ora) {
        verificaUnicita(null, codiceFiscale, email);
        Utente utente = new Utente(nome, cognome, dataNascita, codiceFiscale, email, passwordHash,
                cambioPasswordRichiesto, ora);
        utente.sostituisciRuoli(Set.copyOf(ruoli.findByNomeIn(nomiRuoli)));
        return utenti.saveAndFlush(utente);
    }

    /** UC-14, flusso 3a: sostituzione dei cinque dati anagrafici. 404 se non e' un utente, 409 per RB-03. */
    @Transactional
    public UtenteDto correggi(Integer id, DatiAnagraficiRichiesta dati) {
        LocalDate oggi = LocalDate.now(clock);
        Utente utente = trova(id);
        verificaUnicita(id, dati.codiceFiscale(), dati.email());
        utente.correggiAnagrafica(dati.nome(), dati.cognome(), dati.dataNascita(), dati.codiceFiscale(), dati.email());
        utenti.flush();
        return dto(utente, oggi);
    }

    /** UC-17: l'utente modifica solo la propria email (API-12). */
    @Transactional
    public ProfiloDto cambiaEmail(Integer utenteId, ProfiloRichiesta richiesta) {
        LocalDate oggi = LocalDate.now(clock);
        Utente utente = trova(utenteId);
        verificaUnicita(utenteId, null, richiesta.email());
        utente.cambiaEmail(richiesta.email());
        utenti.flush();
        return ProfiloDto.da(utente, TesseraDto.da(tessere.findByUtenteId(utenteId), oggi));
    }

    /**
     * Blocco della riga dell'utente (C-05). Va chiamato come prima lettura di una transazione gia' aperta: per
     * questo la propagazione e' MANDATORY. 404 se l'utente non esiste.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Utente caricaPerAggiornamento(Integer id) {
        return utenti.findByIdForUpdate(id)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO));
    }

    /**
     * Blocca la riga dell'utente senza leggere altro (C-05): per i metodi che subito dopo bloccano un'altra riga
     * (PrestitoService). Se l'utente non esiste: 404 {@code UTENTE_NON_TROVATO}. Transazione gia' aperta (MANDATORY).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bloccaRiga(Integer id) {
        utenti.bloccaRiga(id).orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO));
    }

    /** Un utente e' un account con il ruolo UTENTE: gli altri sono come inesistenti (404). */
    @Transactional(readOnly = true)
    public void verificaUtente(Integer id) {
        if (utenti.contaConRuolo(id, NomeRuolo.UTENTE) == 0) {
            throw new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO);
        }
    }

    /** Riferimento all'utente senza leggerlo, per associarlo a una nuova riga. */
    public Utente riferimento(Integer id) {
        return utenti.getReferenceById(id);
    }

    // ------------------------------------------------------------------ letture

    /** UC-16: ricerca per codice fiscale esatto, email esatta o inizio del cognome (EP-06). */
    @Transactional(readOnly = true)
    public Pagina<UtenteRicercaDto> cerca(String q, int pagina, int dimensione) {
        LocalDate oggi = LocalDate.now(clock);
        Page<Utente> risultato = cercaAccount(Set.of(NomeRuolo.UTENTE), q, pagina, dimensione);
        Map<Integer, Tessera> tessereDegliUtenti = tessereDi(risultato.getContent());
        return Pagina.da(risultato, u -> UtenteRicercaDto.da(u,
                TesseraDto.da(java.util.Optional.ofNullable(tessereDegliUtenti.get(u.getId())), oggi)));
    }

    /** Scheda di un utente (EP-07): anagrafica, ruoli, tessera, prestiti aperti, blocco per ritardo. */
    @Transactional(readOnly = true)
    public UtenteDto scheda(Integer id) {
        return dto(trova(id), LocalDate.now(clock));
    }

    /** Il proprio profilo (EP-12): disponibile con qualunque situazione della tessera. */
    @Transactional(readOnly = true)
    public ProfiloDto profilo(Integer utenteId) {
        LocalDate oggi = LocalDate.now(clock);
        Utente utente = trova(utenteId);
        return ProfiloDto.da(utente, TesseraDto.da(tessere.findByUtenteId(utenteId), oggi));
    }

    /** Q-04: numero di prestiti aperti (il tetto di RB-08 lo applica PrestitoService, dopo il blocco). */
    @Transactional(readOnly = true)
    public int prestitiAperti(Integer utenteId) {
        return (int) utenti.contaPrestitiAperti(utenteId);
    }

    /** Q-05, RB-10: ha un prestito aperto scaduto da piu' di 15 giorni (il giorno 15 no, il 16 si'). */
    @Transactional(readOnly = true)
    public boolean bloccatoPerRitardo(Integer utenteId, LocalDate oggi) {
        return utenti.contaPrestitiScadutiPrima(utenteId, oggi.minusDays(GIORNI_RITARDO_BLOCCO)) > 0;
    }

    // ------------------------------------------------------------------ comuni al modulo

    /** Ricerca paginata tra gli account con almeno uno dei ruoli indicati; {@code q} puo' essere null. */
    Page<Utente> cercaAccount(Collection<NomeRuolo> nomiRuoli, String q, int pagina, int dimensione) {
        String codiceFiscale = null;
        String email = null;
        String prefisso = null;
        if (q != null && !q.isBlank()) {
            String testo = q.strip();
            if (CODICE_FISCALE.matcher(testo).matches()) {
                codiceFiscale = testo.toUpperCase(java.util.Locale.ROOT);
            } else if (testo.contains("@")) {
                email = testo;
            } else {
                prefisso = testo.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
            }
        }
        PageRequest richiesta = PageRequest.of(pagina, dimensione, Sort.by("cognome", "nome", "id"));
        return utenti.cerca(nomiRuoli, codiceFiscale, email, prefisso, richiesta);
    }

    Map<Integer, Tessera> tessereDi(List<Utente> elenco) {
        List<Integer> ids = elenco.stream().map(Utente::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return tessere.findByUtenteIdIn(ids).stream()
                .collect(Collectors.toMap(t -> t.getUtente().getId(), Function.identity()));
    }

    /** Un utente e' un account con il ruolo UTENTE; negli altri casi e' come se non esistesse (404). */
    private Utente trova(Integer id) {
        return utenti.findById(id).filter(u -> u.haRuolo(NomeRuolo.UTENTE))
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO));
    }

    private UtenteDto dto(Utente utente, LocalDate oggi) {
        Integer id = utente.getId();
        return UtenteDto.da(utente, TesseraDto.da(tessere.findByUtenteId(id), oggi), prestitiAperti(id),
                bloccatoPerRitardo(id, oggi));
    }

    /** RB-03: codice fiscale ed email sono unici (anche per il personale). {@code escludiId} e' l'account stesso. */
    void verificaUnicita(Integer escludiId, String codiceFiscale, String email) {
        if (codiceFiscale != null) {
            utenti.findByCodiceFiscale(codiceFiscale).filter(u -> !u.getId().equals(escludiId)).ifPresent(u -> {
                throw new RegolaDiBusinessViolataException(CodiceErrore.CODICE_FISCALE_GIA_REGISTRATO);
            });
        }
        if (email != null) {
            utenti.findByEmail(email).filter(u -> !u.getId().equals(escludiId)).ifPresent(u -> {
                throw new RegolaDiBusinessViolataException(CodiceErrore.EMAIL_GIA_REGISTRATA);
            });
        }
    }

    Ruolo ruolo(NomeRuolo nome) {
        return ruoli.findByNomeIn(Set.of(nome)).get(0);
    }
}
