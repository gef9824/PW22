package it.biblioteca.test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import it.biblioteca.test.DatabaseDiTest.Protezione;

class DatabaseDiTestProtezioneTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "jdbc:mysql://localhost:3306/biblioteca",
            "jdbc:mysql://localhost:3306/biblioteca?connectionTimeZone=Europe/Rome",
            "jdbc:mysql://localhost:3306/biblioteca_test2",
            "jdbc:mysql://localhost:3306/",
            "jdbc:mysql://localhost:3306/test_biblioteca",
            "jdbc:mysql://localhost:3306" })
    @NullSource
    void rifiutaDatabaseCheNonFinisconoConTest(String url) {
        assertThatThrownBy(() -> Protezione.verificaUrl(url)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void accettaDatabaseDiTest() {
        assertThatCode(() -> Protezione.verificaUrl("jdbc:mysql://localhost:3306/biblioteca_test"))
                .doesNotThrowAnyException();
        assertThatCode(() -> Protezione.verificaUrl("jdbc:mysql://localhost:3306/biblioteca_test?useSSL=false"))
                .doesNotThrowAnyException();
    }
}
