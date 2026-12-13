package it.biblioteca.tesseramento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import it.biblioteca.comune.exception.CodiceErrore;
import it.biblioteca.comune.exception.RegolaDiBusinessViolataException;
import it.biblioteca.comune.exception.RisorsaNonTrovataException;
import it.biblioteca.tesseramento.dto.AccountCreatoRisposta;
import it.biblioteca.tesseramento.dto.DatiAnagraficiRichiesta;
import it.biblioteca.tesseramento.dto.NuovoAccountRichiesta;
import it.biblioteca.tesseramento.dto.PreiscrizioneRichiesta;
import it.biblioteca.tesseramento.dto.RegistrazioneRisposta;
import it.biblioteca.tesseramento.dto.TesseraDto;
import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.SituazioneTessera;
import it.biblioteca.tesseramento.repository.UtenteRepository;
import it.biblioteca.tesseramento.service.AccountPersonaleService;
import it.biblioteca.tesseramento.service.TesseraService;
import it.biblioteca.tesseramento.service.UtenteService;
import it.biblioteca.test.ClockDiProva;
import it.biblioteca.test.DatabaseDiTest;

/** RB-01…RB-04, rinnovo (V-10), unicità (RB-03), account del personale (API-14) e blocco della riga utente (C-05). */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ServiziTesseramentoTest {

    @Autowired
    private UtenteService utenteService;
    @Autowired
    private TesseraService tesseraService;
    @Autowired
    private AccountPersonaleService personale;
    @Autowired
    private UtenteRepository utenti;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private ClockDiProva clock;
    @Autowired
    private JdbcTemplate jdbc;

    private static final LocalDateTime GIORNO = LocalDateTime.of(2026, 10, 6, 10, 0);

    private PreiscrizioneRichiesta preiscrizione(String cf, String email) {
        return new PreiscrizioneRichiesta("Mario", "Rossi", LocalDate.of(1990, 4, 12), cf, email, "password-lunga");
    }

    private DatiAnagraficiRichiesta anagrafica(String cf, String email) {
        return new DatiAnagraficiRichiesta("Anna", "Verdi", LocalDate.of(1985, 1, 30), cf, email);
    }

    // ------------------------------------------------------------------ preiscrizione (RB-01) e sportello (RB-02)

    @Test
    void laPreiscrizioneCreaUnUtenteConTesseraInAttesa() {
        clock.fissa(GIORNO);
        var risposta = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it"));

        assertThat(risposta.tessera().situazione()).isEqualTo(SituazioneTessera.IN_ATTESA);
        var scheda = utenteService.scheda(risposta.utenteId());
        assertThat(scheda.ruoli()).containsExactly(NomeRuolo.UTENTE);
        assertThat(scheda.attivo()).isTrue();
        assertThat(scheda.tessera().situazione()).isEqualTo(SituazioneTessera.IN_ATTESA);
        // la password scelta si salva solo come hash BCrypt e non va cambiata al primo accesso
        String hash = jdbc.queryForObject("SELECT password_hash FROM utente", String.class);
        assertThat(hash).startsWith("$2").isNotEqualTo("password-lunga");
        assertThat(passwordEncoder.matches("password-lunga", hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT cambio_password_richiesto FROM utente", Boolean.class)).isFalse();
    }

    @Test
    @DisplayName("La registrazione allo sportello dà tessera attiva e password provvisoria")
    void registrazioneSportelloConTesseraAttiva() {
        clock.fissa(GIORNO);
        RegistrazioneRisposta risposta = utenteService
                .registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "anna@example.it"));

        assertThat(risposta.utente().tessera().situazione()).isEqualTo(SituazioneTessera.VALIDA);
        assertThat(risposta.utente().tessera().dataScadenza()).isEqualTo(LocalDate.of(2027, 10, 6));
        assertThat(risposta.utente().tessera().dataPrimaAttivazione()).isEqualTo(LocalDate.of(2026, 10, 6));
        assertThat(risposta.passwordProvvisoria()).hasSize(12).matches("[A-Za-z0-9]+");
        String hash = jdbc.queryForObject("SELECT password_hash FROM utente", String.class);
        assertThat(passwordEncoder.matches(risposta.passwordProvvisoria(), hash)).isTrue();
        assertThat(jdbc.queryForObject("SELECT cambio_password_richiesto FROM utente", Boolean.class)).isTrue();
        assertThat(risposta.toString()).doesNotContain(risposta.passwordProvvisoria());
    }

    @Test
    void leDuePasswordProvvisorieSonoDiverse() {
        RegistrazioneRisposta a = utenteService.registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "a@example.it"));
        RegistrazioneRisposta b = utenteService.registraAlloSportello(anagrafica("BNCLRA80B41H501Y", "b@example.it"));
        assertThat(a.passwordProvvisoria()).isNotEqualTo(b.passwordProvvisoria());
    }

    // ------------------------------------------------------------------ RB-03

    @Test
    void codiceFiscaleEdEmailSonoUniciAnchePerIlPersonale() {
        utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it"));

        assertThatThrownBy(() -> utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "nuova@example.it")))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.CODICE_FISCALE_GIA_REGISTRATO));
        assertThatThrownBy(() -> utenteService.preiscrivi(preiscrizione("BNCLRA80B41H501Y", "MARIO@Example.it")))
                .as("l'email non distingue le maiuscole")
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.EMAIL_GIA_REGISTRATA));
        // se sono sbagliati entrambi si segnala il codice fiscale (ordine delle schede di 2.4)
        assertThatThrownBy(() -> utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.CODICE_FISCALE_GIA_REGISTRATO));

        // un account del personale occupa gli stessi due valori
        assertThatThrownBy(() -> personale.crea(new NuovoAccountRichiesta("Luca", "Neri", LocalDate.of(1980, 1, 1),
                "BNCLRA80B41H501Y", "mario@example.it", List.of(NomeRuolo.OPERATORE))))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.EMAIL_GIA_REGISTRATA));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM utente", Integer.class)).isEqualTo(1);
    }

    @Test
    void laCorrezioneAnagraficaControllaGliAltriUtentiMaNonSeStessa() {
        int primo = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();
        utenteService.preiscrivi(preiscrizione("BNCLRA80B41H501Y", "laura@example.it"));

        // stessi dati su se stesso: nessun conflitto
        var corretto = utenteService.correggi(primo, anagrafica("RSSMRA90D12H501X", "mario@example.it"));
        assertThat(corretto.nome()).isEqualTo("Anna");
        assertThatThrownBy(() -> utenteService.correggi(primo, anagrafica("BNCLRA80B41H501Y", "mario@example.it")))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.CODICE_FISCALE_GIA_REGISTRATO));
        assertThatThrownBy(() -> utenteService.correggi(999, anagrafica("RSSMRA90D12H501X", "x@example.it")))
                .isInstanceOfSatisfying(RisorsaNonTrovataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.UTENTE_NON_TROVATO));
    }

    // ------------------------------------------------------------------ attivazione e rinnovo (RB-04, V-10)

    @Test
    void attivazioneDellaTesseraInAttesaERifiutoSeGiaAttiva() {
        clock.fissa(GIORNO);
        int id = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();

        TesseraDto tessera = tesseraService.attiva(id);
        assertThat(tessera.situazione()).isEqualTo(SituazioneTessera.VALIDA);
        assertThat(tessera.dataScadenza()).isEqualTo(LocalDate.of(2027, 10, 6));

        assertThatThrownBy(() -> tesseraService.attiva(id)).isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.TESSERA_GIA_ATTIVA));
        assertThatThrownBy(() -> tesseraService.attiva(999)).isInstanceOfSatisfying(RisorsaNonTrovataException.class,
                e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.UTENTE_NON_TROVATO));
    }

    @Test
    @DisplayName("Il personale con ruolo UTENTE riceve la tessera già attiva; senza quel ruolo non è un utente")
    void personaleConRuoloUtenteHaTesseraAttiva() {
        clock.fissa(GIORNO);
        AccountCreatoRisposta soloOperatore = personale.crea(new NuovoAccountRichiesta("Luca", "Neri",
                LocalDate.of(1980, 1, 1), "NRELCU80A01H501A", "luca@example.it", List.of(NomeRuolo.OPERATORE)));
        AccountCreatoRisposta anche = personale.crea(new NuovoAccountRichiesta("Gina", "Blu", LocalDate.of(1981, 2, 2),
                "BLUGNI81B42H501B", "gina@example.it", List.of(NomeRuolo.BIBLIOTECARIO, NomeRuolo.UTENTE)));

        assertThat(anche.account().tessera().situazione()).isEqualTo(SituazioneTessera.ASSENTE);
        assertThat(tesseraService.attiva(anche.account().id()).situazione()).isEqualTo(SituazioneTessera.VALIDA);

        // chi ha solo ruoli di servizio non è un "utente": per EP-10, EP-11, EP-07 non esiste (404)
        assertThatThrownBy(() -> tesseraService.attiva(soloOperatore.account().id()))
                .isInstanceOf(RisorsaNonTrovataException.class);
        assertThatThrownBy(() -> tesseraService.rinnova(soloOperatore.account().id()))
                .isInstanceOf(RisorsaNonTrovataException.class);
        assertThatThrownBy(() -> utenteService.scheda(soloOperatore.account().id()))
                .isInstanceOf(RisorsaNonTrovataException.class);
    }

    @Test
    void ilRinnovoSegueLeRegoleDiC07() {
        clock.fissa(LocalDateTime.of(2026, 3, 10, 9, 0));
        int id = utenteService.registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "anna@example.it"))
                .utente().id();                                   // scade il 10/03/2027

        clock.fissa(LocalDateTime.of(2027, 2, 20, 9, 0));         // ancora valida: i giorni residui si sommano
        assertThat(tesseraService.rinnova(id).dataScadenza()).isEqualTo(LocalDate.of(2028, 3, 10));

        clock.fissa(LocalDateTime.of(2028, 3, 10, 18, 0));        // giorno della scadenza: ancora valida
        assertThat(tesseraService.rinnova(id).dataScadenza()).isEqualTo(LocalDate.of(2029, 3, 10));

        clock.fissa(LocalDateTime.of(2030, 1, 15, 9, 0));         // scaduta: riparte da oggi
        TesseraDto dopo = tesseraService.rinnova(id);
        assertThat(dopo.situazione()).isEqualTo(SituazioneTessera.VALIDA);
        assertThat(dopo.dataScadenza()).isEqualTo(LocalDate.of(2031, 1, 15));
        assertThat(dopo.dataPrimaAttivazione()).isEqualTo(LocalDate.of(2026, 3, 10));
    }

    @Test
    void ilRinnovoDiUnaTesseraInAttesaOAssenteDa409() {
        int inAttesa = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();
        int senzaTessera = personale.crea(new NuovoAccountRichiesta("Gina", "Blu", LocalDate.of(1981, 2, 2),
                "BLUGNI81B42H501B", "gina@example.it", List.of(NomeRuolo.OPERATORE, NomeRuolo.UTENTE)))
                .account().id();

        for (int id : new int[] { inAttesa, senzaTessera }) {
            assertThatThrownBy(() -> tesseraService.rinnova(id)).isInstanceOfSatisfying(
                    RegolaDiBusinessViolataException.class,
                    e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.RINNOVO_NON_CONSENTITO));
        }
    }

    @Test
    @DisplayName("Due persone rinnovano in contemporanea la stessa tessera senza perdere un aggiornamento")
    void rinnoviSimultaneiDellaStessaTessera() throws Exception {
        clock.fissa(GIORNO);
        int id = utenteService.registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "anna@example.it"))
                .utente().id();                                   // scade il 06/10/2027

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch via = new CountDownLatch(1);
        try {
            List<Future<TesseraDto>> esiti = List.of(
                    pool.submit(() -> { via.await(); return tesseraService.rinnova(id); }),
                    pool.submit(() -> { via.await(); return tesseraService.rinnova(id); }));
            via.countDown();
            for (Future<TesseraDto> esito : esiti) {
                esito.get();
            }
        } finally {
            pool.shutdownNow();
        }
        // il blocco della riga dell'utente (C-05) mette le due richieste in fila: 12 + 12 + 12 mesi
        assertThat(tesseraService.situazione(id, LocalDate.of(2026, 10, 6)).dataScadenza())
                .isEqualTo(LocalDate.of(2029, 10, 6));
    }

    // ------------------------------------------------------------------ verificaValida (unico punto di controllo)

    @Test
    void verificaValidaDistingueAssenteInAttesaScadutaEValida() {
        LocalDate oggi = LocalDate.of(2026, 10, 6);
        int inAttesa = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();
        int senzaTessera = personale.crea(new NuovoAccountRichiesta("Gina", "Blu", LocalDate.of(1981, 2, 2),
                "BLUGNI81B42H501B", "gina@example.it", List.of(NomeRuolo.OPERATORE, NomeRuolo.UTENTE)))
                .account().id();
        clock.fissa(LocalDateTime.of(2025, 10, 6, 9, 0));
        int scadutaIl = utenteService.registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "anna@example.it"))
                .utente().id();                                   // scade il 06/10/2026 compreso

        assertThatThrownBy(() -> tesseraService.verificaValida(senzaTessera, oggi))
                .hasMessage("Tessera assente.");
        assertThatThrownBy(() -> tesseraService.verificaValida(inAttesa, oggi))
                .hasMessage("Tessera in attesa di attivazione.");
        tesseraService.verificaValida(scadutaIl, oggi); // giorno della scadenza: valida
        assertThatThrownBy(() -> tesseraService.verificaValida(scadutaIl, oggi.plusDays(1)))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class, e -> {
                    assertThat(e.getCodice()).isEqualTo(CodiceErrore.TESSERA_NON_VALIDA);
                    assertThat(e.getMessage()).isEqualTo("Tessera scaduta il 06/10/2026.");
                });
    }

    // ------------------------------------------------------------------ prestiti (Q-04, Q-05) e blocco (RB-10)

    @Test
    @DisplayName("Il blocco per ritardo scatta dal giorno 16 e i conteggi considerano solo i prestiti aperti")
    void bloccoPerRitardoDalGiorno16SoloPrestitiAperti() {
        LocalDate oggi = LocalDate.of(2026, 10, 6);
        int id = utenteService.registraAlloSportello(anagrafica("VRDNNA85A70H501Z", "anna@example.it")).utente().id();
        int genere = inserisci("INSERT INTO genere (nome) VALUES ('G')");
        int titolo = inserisci("INSERT INTO titolo (titolo, genere_id) VALUES ('T', " + genere + ")");
        int[] copie = new int[3];
        for (int n = 0; n < copie.length; n++) {
            copie[n] = inserisci("INSERT INTO copia (titolo_id, codice_inventario) VALUES (" + titolo + ", 'INV-" + n + "')");
        }
        assertThat(utenteService.prestitiAperti(id)).isZero();
        assertThat(utenteService.bloccatoPerRitardo(id, oggi)).isFalse();

        // scaduto da 15 giorni (inizio 22/08, scadenza 21/09): ancora consentito
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, '2026-08-22')", id, copie[0]);
        assertThat(utenteService.bloccatoPerRitardo(id, oggi)).isFalse();
        // un prestito chiuso, anche se molto vecchio, non conta
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio, data_restituzione) "
                + "VALUES (?, ?, '2026-01-01', '2026-03-01')", id, copie[1]);
        assertThat(utenteService.bloccatoPerRitardo(id, oggi)).isFalse();
        assertThat(utenteService.prestitiAperti(id)).isEqualTo(1);
        // scaduto da 16 giorni (inizio 21/08, scadenza 20/09): bloccato
        jdbc.update("INSERT INTO prestito (utente_id, copia_id, data_inizio) VALUES (?, ?, '2026-08-21')", id, copie[2]);
        assertThat(utenteService.bloccatoPerRitardo(id, oggi)).isTrue();
        assertThat(utenteService.prestitiAperti(id)).isEqualTo(2);
        assertThat(utenteService.bloccatoPerRitardo(id, oggi.minusDays(1)))
                .as("il giorno prima il ritardo era di 15 giorni").isFalse();

        clock.fissa(oggi.atTime(10, 0));
        var scheda = utenteService.scheda(id);
        assertThat(scheda.prestitiAperti()).isEqualTo(2);
        assertThat(scheda.bloccatoPerRitardo()).isTrue();
    }

    private int inserisci(String sql) {
        var chiavi = new org.springframework.jdbc.support.GeneratedKeyHolder();
        jdbc.update(c -> c.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS), chiavi);
        return chiavi.getKey().intValue();
    }

    @Test
    void personaleAmministratoreEUltimoAmministratore() {
        AccountCreatoRisposta admin = personale.crea(new NuovoAccountRichiesta("Anna", "Admin",
                LocalDate.of(1975, 1, 1), "DMNNNA75A41H501A", "admin@example.it", List.of(NomeRuolo.AMMINISTRATORE)));
        int id = admin.account().id();

        assertThatThrownBy(() -> personale.disattiva(id)).isInstanceOfSatisfying(
                RegolaDiBusinessViolataException.class,
                e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.ULTIMO_AMMINISTRATORE));
        assertThatThrownBy(() -> personale.assegnaRuoli(id, List.of(NomeRuolo.BIBLIOTECARIO)))
                .isInstanceOfSatisfying(RegolaDiBusinessViolataException.class,
                        e -> assertThat(e.getCodice()).isEqualTo(CodiceErrore.ULTIMO_AMMINISTRATORE));

        // con un secondo amministratore attivo si può
        int secondo = personale.crea(new NuovoAccountRichiesta("Bea", "Admin", LocalDate.of(1976, 2, 2),
                "DMNBEA76B42H501B", "bea@example.it", List.of(NomeRuolo.AMMINISTRATORE))).account().id();
        assertThat(personale.disattiva(id).attivo()).isFalse();
        // ora è lui l'ultimo
        assertThatThrownBy(() -> personale.disattiva(secondo)).isInstanceOf(RegolaDiBusinessViolataException.class);
        // riattivato il primo, il secondo può lasciare il ruolo
        assertThat(personale.riattiva(id).attivo()).isTrue();
        assertThat(personale.assegnaRuoli(secondo, List.of(NomeRuolo.OPERATORE)).ruoli())
                .containsExactly(NomeRuolo.OPERATORE);
    }

    @Test
    void gliAccountDelPersonaleNonIncludonoGliIscritti() {
        int iscritto = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();
        int staff = personale.crea(new NuovoAccountRichiesta("Luca", "Neri", LocalDate.of(1980, 1, 1),
                "NRELCU80A01H501A", "luca@example.it", List.of(NomeRuolo.OPERATORE))).account().id();

        assertThatThrownBy(() -> personale.scheda(iscritto)).isInstanceOf(RisorsaNonTrovataException.class);
        assertThatThrownBy(() -> personale.disattiva(iscritto)).isInstanceOf(RisorsaNonTrovataException.class);
        assertThatThrownBy(() -> personale.assegnaRuoli(iscritto, List.of(NomeRuolo.OPERATORE)))
                .isInstanceOf(RisorsaNonTrovataException.class);
        assertThat(personale.elenca(null, 0, 20).contenuto()).extracting(a -> a.id()).containsExactly(staff);
        assertThat(utenteService.cerca("Rossi", 0, 20).contenuto()).extracting(u -> u.id()).containsExactly(iscritto);
        assertThat(utenteService.cerca("Neri", 0, 20).contenuto()).as("il personale non e' tra gli utenti").isEmpty();
    }

    @Test
    void laRicercaDistingueCodiceFiscaleEmailEInizioDelCognome() {
        int a = utenteService.preiscrivi(preiscrizione("RSSMRA90D12H501X", "mario@example.it")).utenteId();
        utenteService.preiscrivi(new PreiscrizioneRichiesta("Luisa", "Rosati", LocalDate.of(1991, 5, 5),
                "RSTLSU91E45H501K", "luisa@example.it", "password-lunga"));

        assertThat(utenteService.cerca("RSSMRA90D12H501X", 0, 20).contenuto()).extracting(u -> u.id()).containsExactly(a);
        assertThat(utenteService.cerca("rssmra90d12h501x", 0, 20).contenuto()).as("CF senza maiuscole").hasSize(1);
        assertThat(utenteService.cerca("MARIO@example.IT", 0, 20).contenuto()).extracting(u -> u.id()).containsExactly(a);
        assertThat(utenteService.cerca("Ro", 0, 20).contenuto()).extracting(u -> u.cognome())
                .containsExactly("Rosati", "Rossi");                 // ordinati per cognome
        assertThat(utenteService.cerca("R%", 0, 20).contenuto()).as("il carattere % non e' un jolly").isEmpty();
        assertThat(utenteService.cerca("Ro", 0, 1).totaleElementi()).isEqualTo(2);
        assertThat(utenteService.cerca("Ro", 0, 1).totalePagine()).isEqualTo(2);
        assertThat(Set.of(utenti.count())).containsExactly(2L);
    }
}
