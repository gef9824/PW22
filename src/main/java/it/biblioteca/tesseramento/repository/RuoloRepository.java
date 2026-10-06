package it.biblioteca.tesseramento.repository;

import java.util.Collection;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Ruolo;

public interface RuoloRepository extends JpaRepository<Ruolo, Byte> {

    List<Ruolo> findByNomeIn(Collection<NomeRuolo> nomi);
}
