package it.biblioteca.prestiti.dto;

/** Filtro di EP-35: i prestiti conclusi non sono disponibili al personale (RNF-04), quindi non c'e' CONCLUSI. */
public enum StatoPrestiti {
    APERTI, IN_RITARDO
}
