package it.biblioteca.prenotazioni.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.prenotazioni.entity.Risorsa;
import jakarta.persistence.LockModeType;

public interface RisorsaRepository extends JpaRepository<Risorsa, Short> {

    List<Risorsa> findBySpazioIdOrderByCodiceAsc(Byte spazioId);

    List<Risorsa> findBySpazioIdInOrderByCodiceAsc(Collection<Byte> spazioIds);

    /** uq_risorsa_codice e' (spazio, codice): il confronto non distingue le maiuscole. */
    Optional<Risorsa> findBySpazioIdAndCodice(Byte spazioId, String codice);

    long countBySpazioId(Byte spazioId);

    /** Numero di risorse attive di uno spazio. */
    long countBySpazioIdAndAttivaTrue(Byte spazioId);

    /** Blocco della riga della risorsa (ordine dei blocchi: utente, poi risorsa, C-05). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Risorsa r where r.id = :id")
    Optional<Risorsa> findByIdForUpdate(@Param("id") Short id);

    /**
     * Q-08, la «Smart Query»: risorse attive di uno spazio libere nella fascia. Una confermata non ancora chiusa dal job
     * occupa solo fino a hh:15:59: {@code limite} e' {@code ora - 16 minuti}, calcolato da {@code Fascia} (una
     * confermata occupa se {@code inizio_fascia > limite}).
     */
    @Query("select r from Risorsa r where r.spazio.id = :spazioId and r.attiva = true and not exists ("
            + "select 1 from Prenotazione p where p.risorsa = r and p.inizioFascia = :fascia and "
            + "(p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.UTILIZZATA or "
            + "(p.stato = it.biblioteca.prenotazioni.entity.StatoPrenotazione.CONFERMATA and p.inizioFascia > :limite))) "
            + "order by r.codice, r.id")
    List<Risorsa> liberePerFascia(@Param("spazioId") Byte spazioId, @Param("fascia") LocalDateTime fascia,
            @Param("limite") LocalDateTime limite);
}
