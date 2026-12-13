package it.biblioteca.prestiti.dto;

/** Filtro dei prestiti per il personale: i prestiti conclusi non sono disponibili al personale, quindi non c'è CONCLUSI. */
public enum StatoPrestiti {
    APERTI, IN_RITARDO
}
