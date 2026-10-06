package it.biblioteca.catalogo.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.catalogo.entity.Copia;
import jakarta.persistence.LockModeType;

/**
 * Le query native leggono la tabella {@code prestito} in sola lettura (2.3, C-01): {@code catalogo} non importa classi
 * di {@code prestiti} e non scrive mai su {@code prestito}.
 */
public interface CopiaRepository extends JpaRepository<Copia, Integer> {

    /** Il confronto non distingue le maiuscole (collation del database). */
    @Query("select c from Copia c join fetch c.titolo where c.codiceInventario = :codice")
    Optional<Copia> findByCodiceInventario(@Param("codice") String codice);

    @Query("select c from Copia c where c.titolo.id = :titoloId order by c.codiceInventario")
    List<Copia> findByTitoloOrdinate(@Param("titoloId") Integer titoloId);

    @Query("select c from Copia c join fetch c.titolo where c.id = :id")
    Optional<Copia> findConTitoloById(@Param("id") Integer id);

    /**
     * Blocco della riga della copia ({@code SELECT ... FOR UPDATE}), dal codice di inventario. Senza join con il titolo:
     * non si bloccano altre tabelle. Serve a serializzare prestito, restituzione e ritiro della stessa copia (C-05).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Copia c where c.codiceInventario = :codice")
    Optional<Copia> findByCodiceInventarioForUpdate(@Param("codice") String codice);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Copia c where c.id = :id")
    Optional<Copia> findByIdForUpdate(@Param("id") Integer id);

    /** Q-03: copie disponibili di un titolo (non ritirate e senza prestito aperto), RB-06. */
    @Query(value = "SELECT COUNT(*) FROM copia c WHERE c.titolo_id = :titoloId AND NOT c.ritirata "
            + "AND NOT EXISTS (SELECT 1 FROM prestito p WHERE p.copia_id = c.id AND p.data_restituzione IS NULL)",
            nativeQuery = true)
    long contaDisponibili(@Param("titoloId") Integer titoloId);

    /** Esiste un prestito aperto sulla copia (RB-06, C-09). */
    @Query(value = "SELECT COUNT(*) FROM prestito p WHERE p.copia_id = :copiaId AND p.data_restituzione IS NULL",
            nativeQuery = true)
    long contaPrestitiAperti(@Param("copiaId") Integer copiaId);

    /** Le copie, tra quelle indicate, che hanno un prestito aperto. */
    @Query(value = "SELECT DISTINCT p.copia_id FROM prestito p WHERE p.copia_id IN (:copiaIds) "
            + "AND p.data_restituzione IS NULL", nativeQuery = true)
    List<Integer> copieConPrestitoAperto(@Param("copiaIds") Collection<Integer> copiaIds);

    /** Q-03 per un gruppo di titoli: copie in servizio e copie disponibili, in una sola interrogazione. */
    @Query(value = "SELECT c.titolo_id AS titoloId, "
            + "COUNT(CASE WHEN NOT c.ritirata THEN 1 END) AS inServizio, "
            + "COUNT(CASE WHEN NOT c.ritirata AND NOT EXISTS (SELECT 1 FROM prestito p WHERE p.copia_id = c.id "
            + "AND p.data_restituzione IS NULL) THEN 1 END) AS disponibili "
            + "FROM copia c WHERE c.titolo_id IN (:titoloIds) GROUP BY c.titolo_id", nativeQuery = true)
    List<ConteggioCopie> contaPerTitoli(@Param("titoloIds") Collection<Integer> titoloIds);

    interface ConteggioCopie {
        Integer getTitoloId();

        Long getInServizio();

        Long getDisponibili();
    }
}
