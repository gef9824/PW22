package it.biblioteca.tesseramento;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.StatoTessera;
import it.biblioteca.tesseramento.entity.Tessera;
import it.biblioteca.tesseramento.entity.Utente;
import it.biblioteca.tesseramento.repository.RuoloRepository;
import it.biblioteca.tesseramento.repository.TesseraRepository;
import it.biblioteca.tesseramento.repository.UtenteRepository;
import it.biblioteca.test.DatabaseDiTest;

/**
 * V-03, V-04, V-05, V-08 sulle entita' di tesseramento: validazione dello schema (ENUM, CHAR, TINYINT),
 * colonna generata in sola lettura e riletta dopo la scrittura, blocco della riga dell'utente (C-05) e nomi dei
 * vincoli di unicita' (V-06) sul MySQL vero.
 */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class EntitaTesseramentoTest {

    private static final LocalDateTime ADESSO = LocalDateTime.of(2026, 10, 6, 10, 0);

    @Autowired
    private UtenteRepository utenti;
    @Autowired
    private TesseraRepository tessere;
    @Autowired
    private RuoloRepository ruoli;
    @Autowired
    private PlatformTransactionManager transazioni;
    @Autowired
    private JdbcTemplate jdbc;

    private TransactionTemplate tx() {
        return new TransactionTemplate(transazioni);
    }

    private Utente nuovoUtente(String cf, String email) {
        Utente u = new Utente("Mario", "Rossi", LocalDate.of(1990, 4, 12), cf, email, "hash", false, ADESSO);
        u.aggiungiRuolo(ruoli.findByNomeIn(Set.of(NomeRuolo.UTENTE)).get(0));
        return u;
    }

    @Test
    void iRuoliDiRiferimentoSiLeggonoConLEnumerazione() {
        List<NomeRuolo> nomi = ruoli.findAll().stream().map(r -> r.getNome()).toList();
        assertThat(nomi).containsExactlyInAnyOrder(NomeRuolo.values());
    }

    @Test
    void laColonnaGenerataSiRileggeDopoInserimentoEAggiornamento() {
        Integer id = tx().execute(s -> {
            Utente u = utenti.save(nuovoUtente("RSSMRA90D12H501X", "mario@example.it"));
            Tessera t = new Tessera(u, ADESSO);
            t.attiva(LocalDate.of(2026, 3, 20));
            Tessera salvata = tessere.saveAndFlush(t);
            // V-05: il valore calcolato dal database e' disponibile subito dopo il flush, senza rilettura esplicita
            assertThat(salvata.getDataScadenza()).isEqualTo(LocalDate.of(2027, 3, 20));
            return u.getId();
        });

        tx().executeWithoutResult(s -> {
            Tessera t = tessere.findByUtenteId(id).orElseThrow();
            assertThat(t.getStato()).isEqualTo(StatoTessera.ATTIVA);
            assertThat(t.getDataScadenza()).isEqualTo(LocalDate.of(2027, 3, 20));
            t.rinnova(LocalDate.of(2027, 2, 20)); // ancora valida: i giorni residui si sommano
            tessere.saveAndFlush(t);
            assertThat(t.getDataScadenza()).isEqualTo(LocalDate.of(2028, 3, 20));
        });
    }

    @Test
    void laScadenzaCalcolataInJavaCoincideConQuellaDelDatabase() {
        // 29 febbraio e fine mese: DATE_ADD(.., INTERVAL 12 MONTH) e plusMonths(12) devono dare lo stesso giorno
        for (LocalDate inizio : List.of(LocalDate.of(2024, 2, 29), LocalDate.of(2026, 1, 31), LocalDate.of(2026, 12, 31),
                LocalDate.of(2025, 2, 28), LocalDate.of(2027, 8, 15))) {
            LocalDate dalDatabase = jdbc.queryForObject("SELECT DATE_ADD(?, INTERVAL 12 MONTH)", LocalDate.class, inizio);
            Tessera t = new Tessera(null, ADESSO);
            t.attiva(inizio);
            assertThat(t.scadenza()).as("inizio %s", inizio).isEqualTo(dalDatabase);
        }
    }

    @Test
    void laColonnaGenerataNonSiScrive() {
        tx().executeWithoutResult(s -> {
            Utente u = utenti.save(nuovoUtente("RSSMRA90D12H501X", "mario@example.it"));
            Tessera t = new Tessera(u, ADESSO);
            t.attiva(LocalDate.of(2026, 3, 20));
            tessere.saveAndFlush(t);
        });
        // nessuna istruzione dell'applicazione ha mai scritto data_scadenza: se lo avesse fatto MySQL avrebbe rifiutato
        assertThat(jdbc.queryForObject("SELECT data_scadenza FROM tessera", LocalDate.class))
                .isEqualTo(LocalDate.of(2027, 3, 20));
    }

    @Test
    void ilBloccoDellaRigaDellUtenteLeggeConForUpdate() {
        Integer id = tx().execute(s -> utenti.save(nuovoUtente("RSSMRA90D12H501X", "mario@example.it")).getId());
        tx().executeWithoutResult(s -> {
            Utente u = utenti.findByIdForUpdate(id).orElseThrow();
            assertThat(u.getEmail()).isEqualTo("mario@example.it");
            assertThat(u.nomiRuoli()).containsExactly(NomeRuolo.UTENTE);
            assertThat(u.personale()).isFalse();
        });
    }

    @Test
    void iVincoliDiUnicitaHannoIlNomeAtteso() {
        tx().executeWithoutResult(s -> utenti.save(nuovoUtente("RSSMRA90D12H501X", "mario@example.it")));

        assertThatThrownBy(() -> tx().executeWithoutResult(
                s -> utenti.saveAndFlush(nuovoUtente("RSSMRA90D12H501X", "altro@example.it"))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_utente_cf");
        assertThatThrownBy(() -> tx().executeWithoutResult(
                s -> utenti.saveAndFlush(nuovoUtente("VRDLGI85M01H501Z", "MARIO@example.it"))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_utente_email");

        // una sola tessera per utente
        Integer id = utenti.findByCodiceFiscale("RSSMRA90D12H501X").orElseThrow().getId();
        tx().executeWithoutResult(s -> tessere.save(new Tessera(utenti.getReferenceById(id), ADESSO)));
        assertThatThrownBy(() -> tx().executeWithoutResult(
                s -> tessere.saveAndFlush(new Tessera(utenti.getReferenceById(id), ADESSO))))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uq_tessera_utente");
    }
}
