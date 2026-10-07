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
 * istante preciso (ad esempio 8:00:59 per l'annullamento) con {@link #fissa(LocalDateTime)}. Un singolo thread puo'
 * avere un orologio tutto suo con {@link #fissaSuQuestoThread(LocalDateTime)}: serve a far "vedere" al job di chiusura
 * un istante diverso da quello del check-in che corre insieme a lui. Prima di ogni prova
 * {@link SchemaPulitoExtension} ripristina l'orologio globale.
 */
public class ClockDiProva extends Clock {

    private volatile Clock corrente = Clock.system(ConfigurazioneTempo.FUSO);
    private final ThreadLocal<Clock> delThread = new ThreadLocal<>();

    private static Clock fisso(LocalDateTime istante) {
        return Clock.fixed(istante.atZone(ConfigurazioneTempo.FUSO).toInstant(), ConfigurazioneTempo.FUSO);
    }

    public void fissa(LocalDateTime istante) {
        corrente = fisso(istante);
    }

    public void ripristina() {
        corrente = Clock.system(ConfigurazioneTempo.FUSO);
        delThread.remove();
    }

    /** Solo il thread chiamante vede questo istante; gli altri thread seguono l'orologio globale. */
    public void fissaSuQuestoThread(LocalDateTime istante) {
        delThread.set(fisso(istante));
    }

    public void ripristinaSuQuestoThread() {
        delThread.remove();
    }

    private Clock attivo() {
        Clock proprio = delThread.get();
        return proprio != null ? proprio : corrente;
    }

    @Override
    public ZoneId getZone() {
        return attivo().getZone();
    }

    @Override
    public Clock withZone(ZoneId zona) {
        return attivo().withZone(zona);
    }

    @Override
    public Instant instant() {
        return attivo().instant();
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
