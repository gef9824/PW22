package it.biblioteca.tesseramento.dto;

import java.util.Locale;

/** Normalizzazione dei dati in ingresso (2.4.2): spazi ai bordi eliminati; codice fiscale in maiuscolo. */
final class Normalizzazione {

    private Normalizzazione() {
    }

    static String testo(String valore) {
        return valore == null ? null : valore.strip();
    }

    static String codiceFiscale(String valore) {
        return valore == null ? null : valore.strip().toUpperCase(Locale.ROOT);
    }
}
