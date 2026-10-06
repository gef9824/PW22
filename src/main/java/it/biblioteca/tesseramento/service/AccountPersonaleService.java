package it.biblioteca.tesseramento.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import it.biblioteca.comune.dto.Pagina;
import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.tesseramento.dto.AccountCreatoRisposta;
import it.biblioteca.tesseramento.dto.AccountDto;
import it.biblioteca.tesseramento.dto.NuovoAccountRichiesta;
import it.biblioteca.tesseramento.dto.TesseraDto;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Ruolo;
import it.biblioteca.tesseramento.entity.Tessera;
import it.biblioteca.tesseramento.entity.Utente;
import it.biblioteca.tesseramento.repository.RuoloRepository;
import it.biblioteca.tesseramento.repository.TesseraRepository;
import it.biblioteca.tesseramento.repository.UtenteRepository;

/**
 * Account del personale (UC-19, EP-14…EP-19). Sono personale gli account con almeno un ruolo di servizio:
 * per questi servizi un iscritto senza ruoli di servizio e' come se non esistesse (404).
 */
@Service
public class AccountPersonaleService {

    private static final Set<NomeRuolo> RUOLI_DI_SERVIZIO = EnumSet.copyOf(
            Arrays.stream(NomeRuolo.values()).filter(NomeRuolo::diServizio).toList());

    private final UtenteRepository utenti;
    private final TesseraRepository tessere;
    private final RuoloRepository ruoli;
    private final UtenteService utenteService;
    private final PasswordEncoder passwordEncoder;
    private final GeneratorePassword generatorePassword;
    private final Clock clock;

    public AccountPersonaleService(UtenteRepository utenti, TesseraRepository tessere, RuoloRepository ruoli,
            UtenteService utenteService, PasswordEncoder passwordEncoder, GeneratorePassword generatorePassword,
            Clock clock) {
        this.utenti = utenti;
        this.tessere = tessere;
        this.ruoli = ruoli;
        this.utenteService = utenteService;
        this.passwordEncoder = passwordEncoder;
        this.generatorePassword = generatorePassword;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Pagina<AccountDto> elenca(String q, int pagina, int dimensione) {
        LocalDate oggi = LocalDate.now(clock);
        Page<Utente> risultato = utenteService.cercaAccount(RUOLI_DI_SERVIZIO, q, pagina, dimensione);
        Map<Integer, Tessera> tessereDegliAccount = utenteService.tessereDi(risultato.getContent());
        return Pagina.da(risultato, u -> AccountDto.da(u,
                TesseraDto.da(Optional.ofNullable(tessereDegliAccount.get(u.getId())), oggi)));
    }

    @Transactional(readOnly = true)
    public AccountDto scheda(Integer id) {
        LocalDate oggi = LocalDate.now(clock);
        Utente account = utenti.findById(id).filter(Utente::personale)
                .orElseThrow(() -> new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO));
        return dto(account, oggi);
    }

    /**
     * EP-16: crea l'account con una password provvisoria da cambiare al primo accesso (A-04, API-13). La tessera non
     * si crea: la attiva l'operatore (EP-10).
     */
    @Transactional
    public AccountCreatoRisposta crea(NuovoAccountRichiesta richiesta) {
        LocalDateTime ora = LocalDateTime.now(clock);
        String passwordProvvisoria = generatorePassword.genera();
        Utente account = utenteService.creaUtente(richiesta.nome(), richiesta.cognome(), richiesta.dataNascita(),
                richiesta.codiceFiscale(), richiesta.email(), passwordEncoder.encode(passwordProvvisoria), true,
                Set.copyOf(richiesta.ruoli()), ora);
        return new AccountCreatoRisposta(AccountDto.da(account, TesseraDto.assente()), passwordProvvisoria);
    }

    /**
     * EP-17: sostituisce l'insieme dei ruoli; vale dal prossimo accesso (2.1, §2.1.6). 409
     * {@code ULTIMO_AMMINISTRATORE} se toglie il ruolo all'ultimo amministratore attivo (API-14).
     */
    @Transactional
    public AccountDto assegnaRuoli(Integer id, List<NomeRuolo> nuoviRuoli) {
        LocalDate oggi = LocalDate.now(clock);
        Utente account = bloccaPerModificaDiRuoloOStato(id);
        if (!nuoviRuoli.contains(NomeRuolo.AMMINISTRATORE)) {
            garantisciAltroAmministratore(account);
        }
        Set<Ruolo> nuovi = Set.copyOf(ruoli.findByNomeIn(Set.copyOf(nuoviRuoli)));
        account.sostituisciRuoli(nuovi);
        utenti.flush();
        return dto(account, oggi);
    }

    /** EP-18: l'account non accede piu'; i token gia' emessi restano validi fino alla scadenza (A-05). */
    @Transactional
    public AccountDto disattiva(Integer id) {
        LocalDate oggi = LocalDate.now(clock);
        Utente account = bloccaPerModificaDiRuoloOStato(id);
        garantisciAltroAmministratore(account);
        account.imposta(false);
        utenti.flush();
        return dto(account, oggi);
    }

    /** EP-19. */
    @Transactional
    public AccountDto riattiva(Integer id) {
        LocalDate oggi = LocalDate.now(clock);
        Utente account = bloccaPerModificaDiRuoloOStato(id);
        account.imposta(true);
        utenti.flush();
        return dto(account, oggi);
    }

    /**
     * Prima lettura: gli amministratori attivi, bloccati in ordine di id, cosi' due amministratori che si tolgono il
     * ruolo a vicenda non possono passare insieme il controllo di API-14. Poi la riga dell'account.
     */
    private Utente bloccaPerModificaDiRuoloOStato(Integer id) {
        utenti.findAttiviConRuoloForUpdate(NomeRuolo.AMMINISTRATORE);
        Utente account = utenteService.caricaPerAggiornamento(id);
        if (!account.personale()) {
            throw new RisorsaNonTrovataException(CodiceErrore.UTENTE_NON_TROVATO);
        }
        return account;
    }

    /** API-14: se l'account e' un amministratore attivo, ne deve restare almeno un altro. */
    private void garantisciAltroAmministratore(Utente account) {
        if (account.isAttivo() && account.haRuolo(NomeRuolo.AMMINISTRATORE)) {
            long altri = utenti.findAttiviConRuoloForUpdate(NomeRuolo.AMMINISTRATORE).stream()
                    .filter(u -> !u.getId().equals(account.getId())).count();
            if (altri == 0) {
                throw new RegolaDiBusinessViolataException(CodiceErrore.ULTIMO_AMMINISTRATORE);
            }
        }
    }

    private AccountDto dto(Utente account, LocalDate oggi) {
        return AccountDto.da(account, TesseraDto.da(tessere.findByUtenteId(account.getId()), oggi));
    }
}
