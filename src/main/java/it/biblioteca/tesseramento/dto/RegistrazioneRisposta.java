package it.biblioteca.tesseramento.dto;

/** EP-08: l'utente e la password provvisoria, mostrata solo qui (API-13). Mai nei log: toString la omette. */
public record RegistrazioneRisposta(UtenteDto utente, String passwordProvvisoria) {

    @Override
    public String toString() {
        return "RegistrazioneRisposta[utente=" + utente.id() + ", passwordProvvisoria=<omessa>]";
    }
}
