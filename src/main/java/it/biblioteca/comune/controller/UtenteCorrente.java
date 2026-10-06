package it.biblioteca.comune.controller;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * L'utente di una richiesta e' sempre quello del token, mai un parametro (API-03): il soggetto del token e' l'id
 * dell'utente. Sta in {@code comune} perche' lo usano i controller di tutti i moduli, che non devono dipendere da
 * {@code sicurezza}.
 */
public final class UtenteCorrente {

    private UtenteCorrente() {
    }

    public static Integer id(Jwt jwt) {
        return Integer.valueOf(jwt.getSubject());
    }
}
