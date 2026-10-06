package it.biblioteca.comune.controller;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import it.biblioteca.tesseramento.entity.NomeRuolo;

/**
 * Voci del menu per ruolo (2.5, G-03). Un account con piu' ruoli vede l'unione delle voci (D-08); l'amministratore
 * non ha le voci dell'operatore (la gerarchia non lo include). I ruoli ricevuti sono gia' espansi con la gerarchia
 * (il bibliotecario ha anche OPERATORE). Il menu non offre mai voci non consentite; la regola vera resta nel server
 * (un percorso senza il ruolo giusto risponde 403, G-04).
 */
public final class MenuNavigazione {

    public record Voce(String etichetta, String percorso) {
    }

    private MenuNavigazione() {
    }

    public static List<Voce> perRuoli(Set<NomeRuolo> ruoli) {
        List<Voce> voci = new ArrayList<>();
        voci.add(new Voce("Catalogo", "/catalogo"));
        voci.add(new Voce("Spazi", "/spazi"));
        if (ruoli.contains(NomeRuolo.UTENTE)) {
            voci.add(new Voce("Le mie prenotazioni", "/me/prenotazioni"));
            voci.add(new Voce("I miei prestiti", "/me/prestiti"));
            voci.add(new Voce("Il mio profilo", "/me/profilo"));
        }
        if (ruoli.contains(NomeRuolo.OPERATORE)) {
            voci.add(new Voce("Banco prestiti", "/prestiti/registra"));
            voci.add(new Voce("Prestiti in corso", "/prestiti"));
            voci.add(new Voce("Check-in", "/prenotazioni/check-in"));
            voci.add(new Voce("Utenti", "/utenti"));
        }
        if (ruoli.contains(NomeRuolo.BIBLIOTECARIO)) {
            voci.add(new Voce("Titoli e copie", "/titoli/gestione"));
        }
        if (ruoli.contains(NomeRuolo.AMMINISTRATORE)) {
            voci.add(new Voce("Gestione spazi", "/spazi/gestione"));
            voci.add(new Voce("Personale", "/personale"));
            voci.add(new Voce("Dashboard", "/dashboard"));
        }
        return voci;
    }

    /** Pagina iniziale dopo l'accesso (G-04): catalogo per visitatori e utenti, banco prestiti per il personale di sportello, dashboard per l'amministratore. */
    public static String paginaIniziale(Set<NomeRuolo> ruoli) {
        if (ruoli.contains(NomeRuolo.OPERATORE)) {
            return "/prestiti/registra";
        }
        if (ruoli.contains(NomeRuolo.AMMINISTRATORE)) {
            return "/dashboard";
        }
        return "/catalogo";
    }
}
