package it.biblioteca.catalogo.service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Prepara il testo cercato per l'indice FULLTEXT di InnoDB (2.2 §2.2.8, API-18). InnoDB indicizza solo le parole di
 * almeno 3 caratteri (parametro del server) e ignora una lista predefinita di parole: in modalita' booleana un
 * termine obbligatorio di questo tipo non darebbe mai risultati. Quei termini si scartano e si restituiscono
 * all'interfaccia ({@code terminiIgnorati}); sugli altri si cerca per prefisso ({@code +parola*}). Gli operatori
 * della modalita' booleana scritti dall'utente non hanno effetto: si tengono solo lettere e cifre.
 */
public record TerminiDiRicerca(List<String> utili, List<String> ignorati) {

    private static final Pattern NON_ALFANUMERICI = Pattern.compile("[^\\p{L}\\p{N}]+");

    public static TerminiDiRicerca analizza(String testo, int lunghezzaMinima, Set<String> stopword) {
        Set<String> utili = new LinkedHashSet<>();
        Set<String> ignorati = new LinkedHashSet<>();
        if (testo != null) {
            for (String parola : NON_ALFANUMERICI.split(testo.toLowerCase(Locale.ROOT))) {
                if (parola.isEmpty()) {
                    continue;
                }
                if (parola.codePointCount(0, parola.length()) < lunghezzaMinima || stopword.contains(parola)) {
                    ignorati.add(parola);
                } else {
                    utili.add(parola);
                }
            }
        }
        return new TerminiDiRicerca(new ArrayList<>(utili), new ArrayList<>(ignorati));
    }

    /** Espressione per {@code MATCH ... AGAINST (... IN BOOLEAN MODE)}: ogni termine obbligatorio, per prefisso. */
    public String espressioneBooleana() {
        StringBuilder b = new StringBuilder();
        for (String termine : utili) {
            if (b.length() > 0) {
                b.append(' ');
            }
            b.append('+').append(termine).append('*');
        }
        return b.toString();
    }

    public boolean nessunTermineUtile() {
        return utili.isEmpty();
    }
}
