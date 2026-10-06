package it.biblioteca.prestiti.repository;

import java.time.LocalDate;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.prestiti.entity.Prestito;
import jakarta.persistence.LockModeType;

/**
 * Il conteggio dei prestiti aperti di un utente e il blocco per ritardo (Q-04, Q-05) non sono qui: sono le query
 * native di {@code UtenteRepository}, che {@code PrestitoService} usa tramite {@code UtenteService} (stesse query della
 * scheda utente, soglie passate dal servizio).
 */
public interface PrestitoRepository extends JpaRepository<Prestito, Integer> {

    /** RB-07: esiste un prestito aperto sulla copia (la garanzia finale e' uq_prestito_copia_aperto). */
    boolean existsByCopiaIdAndDataRestituzioneIsNull(Integer copiaId);

    /** Il prestito aperto di una copia, con la riga bloccata (SD-2, C-05). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Prestito p where p.copia.id = :copiaId and p.dataRestituzione is null")
    Optional<Prestito> findApertoByCopiaIdForUpdate(@Param("copiaId") Integer copiaId);

    /** EP-33: il prestito aperto con utente, copia e titolo. */
    @Query("select p from Prestito p join fetch p.utente join fetch p.copia c join fetch c.titolo "
            + "where c.id = :copiaId and p.dataRestituzione is null")
    Optional<Prestito> findApertoConDettagli(@Param("copiaId") Integer copiaId);

    /**
     * EP-35: prestiti aperti, tutti o solo in ritardo ({@code scadenza < oggi}), di tutti o di un utente, per scadenza
     * crescente. {@code oggi} lo passa il servizio (C-03).
     */
    @Query(value = "select p from Prestito p join fetch p.utente join fetch p.copia c join fetch c.titolo "
            + "where p.dataRestituzione is null and (:soloInRitardo = false or p.dataScadenza < :oggi) "
            + "and (:utenteId is null or p.utente.id = :utenteId) order by p.dataScadenza, p.id",
            countQuery = "select count(p) from Prestito p where p.dataRestituzione is null "
                    + "and (:soloInRitardo = false or p.dataScadenza < :oggi) "
                    + "and (:utenteId is null or p.utente.id = :utenteId)")
    Page<Prestito> findAperti(@Param("soloInRitardo") boolean soloInRitardo, @Param("oggi") LocalDate oggi,
            @Param("utenteId") Integer utenteId, Pageable pagina);

    /** EP-36, in corso: scadenza crescente. */
    @Query(value = "select p from Prestito p join fetch p.copia c join fetch c.titolo "
            + "where p.utente.id = :utenteId and p.dataRestituzione is null order by p.dataScadenza, p.id",
            countQuery = "select count(p) from Prestito p where p.utente.id = :utenteId and p.dataRestituzione is null")
    Page<Prestito> findInCorsoDi(@Param("utenteId") Integer utenteId, Pageable pagina);

    /** EP-36, storico letture: dal piu' recente. */
    @Query(value = "select p from Prestito p join fetch p.copia c join fetch c.titolo "
            + "where p.utente.id = :utenteId and p.dataRestituzione is not null "
            + "order by p.dataRestituzione desc, p.id desc",
            countQuery = "select count(p) from Prestito p where p.utente.id = :utenteId and p.dataRestituzione is not null")
    Page<Prestito> findConclusiDi(@Param("utenteId") Integer utenteId, Pageable pagina);
}
