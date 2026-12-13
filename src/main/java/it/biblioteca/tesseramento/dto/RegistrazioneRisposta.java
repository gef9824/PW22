package it.biblioteca.tesseramento.dto;

/** L'utente e la password provvisoria, mostrata solo qui. Mai nei log: toString la omette. */
public record RegistrazioneRisposta(UtenteDto utente, String passwordProvvisoria) {

    @Override
    public String toString() {
        return "RegistrazioneRisposta[utente=" + utente.id() + ", passwordProvvisoria=<omessa>]";
    }
}
