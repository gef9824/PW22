package it.biblioteca.tesseramento.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import it.biblioteca.tesseramento.entity.Tessera;

public interface TesseraRepository extends JpaRepository<Tessera, Integer> {

    /** Q-01, Q-02: la tessera di un utente, se esiste. */
    Optional<Tessera> findByUtenteId(Integer utenteId);

    /** Le tessere di un gruppo di utenti, per gli elenchi (una sola interrogazione). */
    List<Tessera> findByUtenteIdIn(Collection<Integer> utenteIds);
}
