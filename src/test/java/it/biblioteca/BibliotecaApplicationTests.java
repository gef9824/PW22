package it.biblioteca;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import it.biblioteca.test.DatabaseDiTest;

/** Avvia l'applicazione sul database di test (ddl-auto=validate). Si salta se BIBLIOTECA_TEST_DB_URL non è impostata. */
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class BibliotecaApplicationTests {

    @Test
    void contextLoads() {
    }

}
