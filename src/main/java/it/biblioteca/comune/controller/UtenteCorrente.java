package it.biblioteca.comune.controller;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * L'utente di una richiesta è sempre quello del token, mai un parametro: il soggetto del token è l'id
 * dell'utente. Sta in {@code comune} perché lo usano i controller di tutti i moduli, che non devono dipendere da
 * {@code sicurezza}.
 */
public final class UtenteCorrente {

    private UtenteCorrente() {
    }

    public static Integer id(Jwt jwt) {
        return Integer.valueOf(jwt.getSubject());
    }
}
