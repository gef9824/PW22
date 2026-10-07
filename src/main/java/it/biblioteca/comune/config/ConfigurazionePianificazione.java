package it.biblioteca.comune.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Attiva i compiti pianificati (ChiusuraPrenotazioniJob). Si spegne con {@code biblioteca.pianificazione.attiva=false}:
 * lo fanno i test, dove il job non parte da solo e si invoca a mano con il Clock sostituito (V-11).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "biblioteca.pianificazione.attiva", havingValue = "true", matchIfMissing = true)
public class ConfigurazionePianificazione {
}
