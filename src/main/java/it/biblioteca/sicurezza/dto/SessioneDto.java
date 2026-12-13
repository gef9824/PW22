package it.biblioteca.sicurezza.dto;

import java.util.List;

import it.biblioteca.tesseramento.entity.NomeRuolo;

/** Identità della sessione: serve al front-end per il menu e per sapere se la password è provvisoria. */
public record SessioneDto(Integer id, String nome, String cognome, List<NomeRuolo> ruoli,
        boolean cambioPasswordRichiesto) {
}
