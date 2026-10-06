package it.biblioteca.tesseramento.service;

import java.security.SecureRandom;

import org.springframework.stereotype.Component;

/**
 * Password provvisorie (API-13): 12 caratteri con {@link SecureRandom}, senza i caratteri facili da confondere
 * (0 O 1 l I). Il valore compare solo nella risposta che lo crea: questa classe non lo scrive in nessun log.
 */
@Component
public class GeneratorePassword {

    static final String ALFABETO = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
    static final int LUNGHEZZA = 12;

    private final SecureRandom casuale = new SecureRandom();

    public String genera() {
        StringBuilder password = new StringBuilder(LUNGHEZZA);
        for (int i = 0; i < LUNGHEZZA; i++) {
            password.append(ALFABETO.charAt(casuale.nextInt(ALFABETO.length())));
        }
        return password.toString();
    }
}
