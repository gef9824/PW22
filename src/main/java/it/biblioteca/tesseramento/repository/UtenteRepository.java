package it.biblioteca.tesseramento.repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Utente;
import jakarta.persistence.LockModeType;

public interface UtenteRepository extends JpaRepository<Utente, Integer> {

    /** Controllo anticipato (la garanzia è uq_utente_email). Il confronto non distingue le maiuscole. */
    Optional<Utente> findByEmail(String email);

    /** Controllo anticipato (la garanzia è uq_utente_cf). */
    Optional<Utente> findByCodiceFiscale(String codiceFiscale);

    /**
     * Blocco della riga dell'utente: {@code SELECT ... FOR UPDATE}. Deve essere la prima lettura della
     * transazione.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Utente u where u.id = :id")
    Optional<Utente> findByIdForUpdate(@Param("id") Integer id);

    /**
     * Blocca solo la riga dell'utente ({@code SELECT id ... FOR UPDATE}) senza caricare l'entità: la lettura non fa partire
     * altre interrogazioni (come quella dei ruoli) prima del blocco successivo (vedi PrestitoService).
     */
    @Query(value = "SELECT id FROM utente WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Integer> bloccaRiga(@Param("id") Integer id);

    /** Conta le righe di utente con quell'id e quel ruolo (0 o 1). */
    @Query("select count(u) from Utente u join u.ruoli r where u.id = :id and r.nome = :ruolo")
    long contaConRuolo(@Param("id") Integer id, @Param("ruolo") NomeRuolo ruolo);

    /** Gli utenti attivi con un dato ruolo, bloccati in ordine di id (controllo dell'ultimo amministratore). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Utente u where u.attivo = true "
            + "and exists (select r.id from u.ruoli r where r.nome = :ruolo) order by u.id")
    List<Utente> findAttiviConRuoloForUpdate(@Param("ruolo") NomeRuolo ruolo);

    /**
     * Ricerca di utenti e personale: tra gli account con almeno uno dei ruoli indicati, per codice fiscale esatto, email
     * esatta o inizio del cognome (i parametri non usati sono null). {@code prefisso} è già preparato con
     * {@code !} come carattere di escape e {@code %} finale.
     */
    @Query("select u from Utente u where exists (select r.id from u.ruoli r where r.nome in :ruoli) "
            + "and (:codiceFiscale is null or u.codiceFiscale = :codiceFiscale) "
            + "and (:email is null or u.email = :email) "
            + "and (:prefisso is null or u.cognome like :prefisso escape '!')")
    Page<Utente> cerca(@Param("ruoli") Collection<NomeRuolo> ruoli, @Param("codiceFiscale") String codiceFiscale,
            @Param("email") String email, @Param("prefisso") String prefisso, Pageable pageable);

    /**
     * Prestiti aperti, letti in sola lettura dalla tabella {@code prestito}: tesseramento non dipende
     * dal modulo prestiti. Il tetto lo applica il servizio, non l'SQL.
     */
    @Query(value = "SELECT COUNT(*) FROM prestito WHERE utente_id = :utenteId AND data_restituzione IS NULL",
            nativeQuery = true)
    long contaPrestitiAperti(@Param("utenteId") Integer utenteId);

    /**
     * I prestiti aperti con scadenza anteriore a {@code soglia}. La soglia (oggi meno 15 giorni) la
     * calcola il servizio.
     */
    @Query(value = "SELECT COUNT(*) FROM prestito WHERE utente_id = :utenteId AND data_restituzione IS NULL "
            + "AND data_scadenza < :soglia", nativeQuery = true)
    long contaPrestitiScadutiPrima(@Param("utenteId") Integer utenteId, @Param("soglia") LocalDate soglia);
}
