package it.biblioteca.prenotazioni.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import it.biblioteca.prenotazioni.entity.Spazio;

public interface SpazioRepository extends JpaRepository<Spazio, Byte> {

    List<Spazio> findAllByOrderByIdAsc();

    /** Il confronto non distingue maiuscole e accenti (collation): controllo anticipato di uq_spazio_nome. */
    Optional<Spazio> findByNome(String nome);
}
