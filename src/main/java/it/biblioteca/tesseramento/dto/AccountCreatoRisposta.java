package it.biblioteca.tesseramento.dto;

/** L'account e la password provvisoria, mostrata solo qui. Mai nei log: toString la omette. */
public record AccountCreatoRisposta(AccountDto account, String passwordProvvisoria) {

    @Override
    public String toString() {
        return "AccountCreatoRisposta[account=" + account.id() + ", passwordProvvisoria=<omessa>]";
    }
}
