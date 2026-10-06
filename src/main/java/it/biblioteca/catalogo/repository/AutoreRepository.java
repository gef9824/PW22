package it.biblioteca.catalogo.repository;

import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import it.biblioteca.catalogo.entity.Autore;

public interface AutoreRepository extends JpaRepository<Autore, Integer> {

    /** EP-23: inizio del cognome; {@code prefisso} e' gia' preparato con {@code !} come escape e {@code %} finale. */
    @Query("select a from Autore a where a.cognome like :prefisso escape '!' order by a.cognome, a.nome, a.id")
    List<Autore> cercaPerCognome(@Param("prefisso") String prefisso, Pageable limite);
}
