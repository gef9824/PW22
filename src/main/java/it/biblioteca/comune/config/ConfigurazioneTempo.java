package it.biblioteca.comune.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Orologio unico dell'applicazione (A-11, C-03): i servizi lo ricevono per iniezione e nei test si sostituisce. */
@Configuration
public class ConfigurazioneTempo {

    public static final ZoneId FUSO = ZoneId.of("Europe/Rome");

    @Bean
    public Clock clock() {
        return Clock.system(FUSO);
    }
}
