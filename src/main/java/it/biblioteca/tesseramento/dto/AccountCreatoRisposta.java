package it.biblioteca.tesseramento.dto;

/** EP-16: l'account e la password provvisoria, mostrata solo qui (API-13). Mai nei log: toString la omette. */
public record AccountCreatoRisposta(AccountDto account, String passwordProvvisoria) {

    @Override
    public String toString() {
        return "AccountCreatoRisposta[account=" + account.id() + ", passwordProvvisoria=<omessa>]";
    }
}
