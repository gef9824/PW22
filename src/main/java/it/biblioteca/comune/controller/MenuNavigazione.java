package it.biblioteca.comune.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Voci del menu per ruolo (2.5, G-03). Un account con piu' ruoli vede l'unione delle voci (D-08); l'amministratore
 * non ha le voci dell'operatore (la gerarchia non lo include). I ruoli ricevuti sono i nomi (UTENTE, OPERATORE,
 * BIBLIOTECARIO, AMMINISTRATORE) gia' espansi con la gerarchia: il bibliotecario ha anche OPERATORE. Il menu non offre
 * mai voci non consentite; la regola vera resta nel server (un percorso senza il ruolo giusto risponde 403, G-04).
 *
 * <p>Lavora sui nomi dei ruoli e non sulle classi di {@code tesseramento}: il modulo {@code comune} non dipende da
 * nessun altro (2.3).
 */
public final class MenuNavigazione {

    public static final String UTENTE = "UTENTE";
    public static final String OPERATORE = "OPERATORE";
    public static final String BIBLIOTECARIO = "BIBLIOTECARIO";
    public static final String AMMINISTRATORE = "AMMINISTRATORE";

    public record Voce(String etichetta, String percorso) {
    }

    private MenuNavigazione() {
    }

    public static List<Voce> perRuoli(Set<String> ruoli) {
        List<Voce> voci = new ArrayList<>();
        voci.add(new Voce("Catalogo", "/catalogo"));
        voci.add(new Voce("Spazi", "/spazi"));
        if (ruoli.contains(UTENTE)) {
            voci.add(new Voce("Le mie prenotazioni", "/me/prenotazioni"));
            voci.add(new Voce("I miei prestiti", "/me/prestiti"));
            voci.add(new Voce("Il mio profilo", "/me/profilo"));
        }
        if (ruoli.contains(OPERATORE)) {
            voci.add(new Voce("Banco prestiti", "/prestiti/registra"));
            voci.add(new Voce("Prestiti in corso", "/prestiti"));
            voci.add(new Voce("Check-in", "/prenotazioni/check-in"));
            voci.add(new Voce("Utenti", "/utenti"));
        }
        if (ruoli.contains(BIBLIOTECARIO)) {
            voci.add(new Voce("Titoli e copie", "/titoli/gestione"));
        }
        if (ruoli.contains(AMMINISTRATORE)) {
            voci.add(new Voce("Gestione spazi", "/spazi/gestione"));
            voci.add(new Voce("Personale", "/personale"));
            voci.add(new Voce("Dashboard", "/dashboard"));
        }
        return voci;
    }

    /** Pagina iniziale dopo l'accesso (G-04): catalogo per visitatori e utenti, banco prestiti per il personale di sportello, dashboard per l'amministratore. */
    public static String paginaIniziale(Set<String> ruoli) {
        if (ruoli.contains(OPERATORE)) {
            return "/prestiti/registra";
        }
        if (ruoli.contains(AMMINISTRATORE)) {
            return "/dashboard";
        }
        return "/catalogo";
    }

    /** Etichetta italiana di un ruolo. */
    public static String etichetta(String ruolo) {
        return switch (ruolo) {
            case UTENTE -> "Utente";
            case OPERATORE -> "Operatore";
            case BIBLIOTECARIO -> "Bibliotecario";
            case AMMINISTRATORE -> "Amministratore";
            default -> ruolo;
        };
    }
}
