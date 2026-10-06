package it.biblioteca.catalogo.repository;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Parametri dell'indice FULLTEXT letti dal server: lunghezza minima delle parole indicizzate e lista predefinita di
 * parole ignorate. Si leggono una volta sola, alla prima ricerca; non si cambia la configurazione del server (2.2).
 */
@Component
public class ParametriFullText {

    private final JdbcClient jdbc;
    private volatile Set<String> stopword;
    private volatile Integer lunghezzaMinima;

    public ParametriFullText(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int lunghezzaMinima() {
        if (lunghezzaMinima == null) {
            lunghezzaMinima = jdbc.sql("SELECT @@innodb_ft_min_token_size").query(Integer.class).single();
        }
        return lunghezzaMinima;
    }

    public Set<String> stopword() {
        if (stopword == null) {
            Set<String> lette = new HashSet<>();
            jdbc.sql("SELECT value FROM information_schema.INNODB_FT_DEFAULT_STOPWORD").query(String.class).list()
                    .forEach(p -> lette.add(p.toLowerCase(Locale.ROOT)));
            stopword = Set.copyOf(lette);
        }
        return stopword;
    }
}
