package it.biblioteca.tesseramento.dto;

import java.time.LocalDate;
import java.util.List;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Utente;

/** Scheda di un utente (EP-07, EP-08, EP-09). Non contiene l'hash della password ne' i prestiti conclusi. */
public record UtenteDto(Integer id, String nome, String cognome, LocalDate dataNascita, String codiceFiscale,
        String email, List<NomeRuolo> ruoli, boolean attivo, TesseraDto tessera, int prestitiAperti,
        boolean bloccatoPerRitardo) {

    public static UtenteDto da(Utente u, TesseraDto tessera, int prestitiAperti, boolean bloccatoPerRitardo) {
        return new UtenteDto(u.getId(), u.getNome(), u.getCognome(), u.getDataNascita(), u.getCodiceFiscale(),
                u.getEmail(), u.nomiRuoli().stream().sorted().toList(), u.isAttivo(), tessera, prestitiAperti,
                bloccatoPerRitardo);
    }
}
