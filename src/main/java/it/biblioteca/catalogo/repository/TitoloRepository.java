package it.biblioteca.catalogo.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.catalogo.entity.Titolo;

public interface TitoloRepository extends JpaRepository<Titolo, Integer> {

    /** RB-05: controllo anticipato (la garanzia e' uq_titolo_isbn). */
    Optional<Titolo> findByIsbn(String isbn);

    /** Titoli con genere e autori in una sola interrogazione (per le pagine di risultati). */
    @Query("select distinct t from Titolo t join fetch t.genere left join fetch t.autori where t.id in :ids")
    List<Titolo> findConAutoriByIdIn(@Param("ids") Collection<Integer> ids);

    @Query("select t from Titolo t join fetch t.genere left join fetch t.autori where t.id = :id")
    Optional<Titolo> findConAutoriById(@Param("id") Integer id);
}
