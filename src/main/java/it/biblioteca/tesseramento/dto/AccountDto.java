package it.biblioteca.tesseramento.dto;

import java.util.List;

import it.biblioteca.tesseramento.entity.NomeRuolo;
import it.biblioteca.tesseramento.entity.Utente;

/** Account del personale (EP-14…EP-19). */
public record AccountDto(Integer id, String nome, String cognome, String codiceFiscale, String email,
        List<NomeRuolo> ruoli, boolean attivo, boolean cambioPasswordRichiesto, TesseraDto tessera) {

    public static AccountDto da(Utente u, TesseraDto tessera) {
        return new AccountDto(u.getId(), u.getNome(), u.getCognome(), u.getCodiceFiscale(), u.getEmail(),
                u.nomiRuoli().stream().sorted().toList(), u.isAttivo(), u.isCambioPasswordRichiesto(), tessera);
    }
}
