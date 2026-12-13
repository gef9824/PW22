package it.biblioteca.comune.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Attiva i compiti pianificati; nei test è spenta con {@code biblioteca.pianificazione.attiva=false}. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "biblioteca.pianificazione.attiva", havingValue = "true", matchIfMissing = true)
public class ConfigurazionePianificazione {
}
