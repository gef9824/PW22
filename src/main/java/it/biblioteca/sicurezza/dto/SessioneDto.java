package it.biblioteca.sicurezza.dto;

import java.util.List;

import it.biblioteca.tesseramento.entity.NomeRuolo;

/** Identita' della sessione (EP-01, EP-04): serve al front-end per il menu e per sapere se la password e' provvisoria. */
public record SessioneDto(Integer id, String nome, String cognome, List<NomeRuolo> ruoli,
        boolean cambioPasswordRichiesto) {
}
