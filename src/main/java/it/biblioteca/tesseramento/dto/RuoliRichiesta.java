package it.biblioteca.tesseramento.dto;

import java.util.List;

import it.biblioteca.tesseramento.validation.RuoliPersonaleValidi;
import it.biblioteca.tesseramento.entity.NomeRuolo;

/** Sostituisce l'insieme dei ruoli. */
public record RuoliRichiesta(@RuoliPersonaleValidi List<NomeRuolo> ruoli) {
}
