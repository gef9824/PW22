package it.biblioteca.comune.dto;

import java.time.LocalDateTime;
import java.util.List;

/** Corpo unico degli errori 4xx. {@code campi} è valorizzato solo per il 400, altrimenti è null. */
public record ErroreDto(String codice, String messaggio, LocalDateTime istante, String percorso,
        List<CampoErrore> campi) {

    public record CampoErrore(String campo, String messaggio) {
    }
}
