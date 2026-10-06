package it.biblioteca.test;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

/**
 * Da usare su ogni test che apre il contesto Spring con il database. Attiva il profilo {@code test} e
 * si rifiuta di partire se il database non ha un nome che finisce con {@code _test}: la ricostruzione delle tabelle
 * prima di ogni prova (SchemaPulitoExtension) non puo' cosi' toccare il database {@code biblioteca}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@ActiveProfiles("test")
@ExtendWith(SchemaPulitoExtension.class)
@Import(ClockDiProva.Configurazione.class)
@ContextConfiguration(initializers = DatabaseDiTest.Protezione.class)
public @interface DatabaseDiTest {

    class Protezione implements ApplicationContextInitializer<ConfigurableApplicationContext> {

        @Override
        public void initialize(ConfigurableApplicationContext contesto) {
            verificaUrl(contesto.getEnvironment().getProperty("spring.datasource.url"));
        }

        /** Lancia {@link IllegalStateException} se l'URL JDBC non punta a un database il cui nome finisce con _test. */
        public static void verificaUrl(String url) {
            String nome = nomeDatabase(url);
            if (nome == null || !nome.endsWith("_test")) {
                throw new IllegalStateException("Rifiuto di avviare i test: il database '" + nome
                        + "' non finisce con _test. Imposta BIBLIOTECA_TEST_DB_URL su uno schema di test.");
            }
        }

        static String nomeDatabase(String url) {
            if (url == null) {
                return null;
            }
            int fine = url.indexOf('?') >= 0 ? url.indexOf('?') : url.length();
            String senzaParametri = url.substring(0, fine);
            int barra = senzaParametri.lastIndexOf('/');
            if (barra < 0 || barra == senzaParametri.length() - 1 || senzaParametri.endsWith("//")) {
                return null;
            }
            return senzaParametri.substring(barra + 1);
        }
    }
}
