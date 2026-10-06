package it.biblioteca.catalogo.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import it.biblioteca.catalogo.entity.Genere;

public interface GenereRepository extends JpaRepository<Genere, Short> {

    List<Genere> findAllByOrderByNomeAscIdAsc();

    /** Il confronto non distingue maiuscole e accenti (collation del database): il controllo anticipato di uq_genere_nome. */
    Optional<Genere> findByNome(String nome);
}
