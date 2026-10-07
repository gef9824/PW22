package it.biblioteca.prenotazioni.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.prenotazioni.entity.Prenotazione;
import it.biblioteca.prenotazioni.entity.StatoPrenotazione;
import jakarta.persistence.LockModeType;

public interface PrenotazioneRepository extends JpaRepository<Prenotazione, Integer> {

    /** Blocco della riga della prenotazione: annullamento e check-in (SD-4, C-05); il job aspetta e poi non la trova piu'. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prenotazione p where p.id = :id")
    Optional<Prenotazione> findByIdForUpdate(@Param("id") Integer id);

    /** Q-07: prenotazioni non annullate dell'utente nel giorno della fascia, {@code [da, a)} (RB-15, M-05). */
    @Query("select count(p) from Prenotazione p where p.utente.id = :utenteId "
            + "and p.stato <> it.biblioteca.prenotazioni.entity.StatoPrenotazione.ANNULLATA "
            + "and p.inizioFascia >= :da and p.inizioFascia < :a")
    long contaNelGiorno(@Param("utenteId") Integer utenteId, @Param("da") LocalDateTime da, @Param("a") LocalDateTime a);

    /** RB-16: la risorsa ha gia' una prenotazione confermata o utilizzata in quella fascia (ultima difesa: l'indice univoco). */
    @Query("select count(p) > 0 from Prenotazione p where p.risorsa.id = :risorsaId and p.inizioFascia = :fascia "
            + "and p.stato in (it.biblioteca.prenotazioni.entity.StatoPrenotazione.CONFERMATA, "
            + "it.biblioteca.prenotazioni.entity.StatoPrenotazione.UTILIZZATA)")
    boolean esisteOccupante(@Param("risorsaId") Short risorsaId, @Param("fascia") LocalDateTime fascia);

    /**
     * Q-11: gli identificativi delle confermate scadute (fascia cominciata da 16 minuti o piu'), in ordine di chiave, con una
     * lettura semplice che non blocca nulla. Ogni riga si chiude poi da sola, con il suo blocco (C-05, C-11).
     * {@code limite} e' {@code ora - 16 minuti}, calcolato da {@code Fascia}.
     */
    @Query("select p.id from Prenotazione p where p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.CONFERMATA "
            + "and p.inizioFascia <= :limite order by p.id")
    List<Integer> idConfermateScadute(@Param("limite") LocalDateTime limite);

    /** Per EP-38: per ogni fascia del giorno, le risorse attive occupate dello spazio (stessa regola di Q-08). */
    @Query("select p.inizioFascia as inizio, count(p) as occupate from Prenotazione p where p.risorsa.spazio.id = :spazioId "
            + "and p.risorsa.attiva = true and p.inizioFascia >= :da and p.inizioFascia < :a and "
            + "(p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.UTILIZZATA or "
            + "(p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.CONFERMATA and p.inizioFascia > :limite)) "
            + "group by p.inizioFascia")
    List<OccupazioneFascia> occupatePerFascia(@Param("spazioId") Byte spazioId, @Param("da") LocalDateTime da,
            @Param("a") LocalDateTime a, @Param("limite") LocalDateTime limite);

    interface OccupazioneFascia {
        LocalDateTime getInizio();

        Long getOccupate();
    }

    /** EP-49: prenotazioni confermate della risorsa che non sono ancora iniziate (fascia da {@code da} in poi). */
    @Query("select count(p) from Prenotazione p where p.risorsa.id = :risorsaId "
            + "and p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.CONFERMATA and p.inizioFascia >= :da")
    long contaConfermateDa(@Param("risorsaId") Short risorsaId, @Param("da") LocalDateTime da);

    /** EP-41: le prenotazioni dell'utente nel periodo e negli stati indicati, per fascia crescente. */
    @Query(value = "select p from Prenotazione p join fetch p.risorsa r join fetch r.spazio "
            + "where p.utente.id = :utenteId and p.inizioFascia >= :da and p.inizioFascia < :a and p.stato in :stati "
            + "order by p.inizioFascia, r.codice, p.id",
            countQuery = "select count(p) from Prenotazione p where p.utente.id = :utenteId "
                    + "and p.inizioFascia >= :da and p.inizioFascia < :a and p.stato in :stati")
    Page<Prenotazione> findDiUtente(@Param("utenteId") Integer utenteId, @Param("da") LocalDateTime da,
            @Param("a") LocalDateTime a, @Param("stati") Collection<StatoPrenotazione> stati, Pageable pagina);

    /** EP-43: le prenotazioni di un giorno (e filtri facoltativi), per fascia e codice della risorsa. */
    @Query(value = "select p from Prenotazione p join fetch p.utente join fetch p.risorsa r join fetch r.spazio "
            + "where p.inizioFascia >= :da and p.inizioFascia < :a and p.stato in :stati "
            + "and (:spazioId is null or r.spazio.id = :spazioId) and (:utenteId is null or p.utente.id = :utenteId) "
            + "order by p.inizioFascia, r.codice, p.id",
            countQuery = "select count(p) from Prenotazione p where p.inizioFascia >= :da and p.inizioFascia < :a "
                    + "and p.stato in :stati and (:spazioId is null or p.risorsa.spazio.id = :spazioId) "
                    + "and (:utenteId is null or p.utente.id = :utenteId)")
    Page<Prenotazione> findDelGiorno(@Param("da") LocalDateTime da, @Param("a") LocalDateTime a,
            @Param("stati") Collection<StatoPrenotazione> stati, @Param("spazioId") Byte spazioId,
            @Param("utenteId") Integer utenteId, Pageable pagina);
}
