package it.biblioteca.test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import it.biblioteca.comune.config.ConfigurazioneTempo;

/**
 * Orologio dei test (C-03, V-11): di norma segue il tempo reale in {@code Europe/Rome}; un test puo' fissarlo a un
 * istante preciso (ad esempio 8:00:59 per l'annullamento) con {@link #fissa(LocalDateTime)}. Prima di ogni prova
 * {@link SchemaPulitoExtension} lo ripristina.
 */
public class ClockDiProva extends Clock {

    private volatile Clock corrente = Clock.system(ConfigurazioneTempo.FUSO);

    public void fissa(LocalDateTime istante) {
        corrente = Clock.fixed(istante.atZone(ConfigurazioneTempo.FUSO).toInstant(), ConfigurazioneTempo.FUSO);
    }

    public void ripristina() {
        corrente = Clock.system(ConfigurazioneTempo.FUSO);
    }

    @Override
    public ZoneId getZone() {
        return corrente.getZone();
    }

    @Override
    public Clock withZone(ZoneId zona) {
        return corrente.withZone(zona);
    }

    @Override
    public Instant instant() {
        return corrente.instant();
    }

    @TestConfiguration
    public static class Configurazione {

        @Bean
        @Primary
        public ClockDiProva clockDiProva() {
            return new ClockDiProva();
        }
    }
}
