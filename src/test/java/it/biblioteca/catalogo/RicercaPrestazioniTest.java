package it.biblioteca.catalogo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;

import it.biblioteca.catalogo.dto.CriterioRicerca;
import it.biblioteca.catalogo.dto.OrdineRicerca;
import it.biblioteca.catalogo.dto.RisultatoRicerca;
import it.biblioteca.catalogo.service.TitoloService;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Prova di regressione per RNF-05 sui volumi dei dati sintetici (18.000 titoli, 25.000 copie): il 95% delle ricerche
 * deve stare sotto il secondo lato server. Etichettata «prestazioni»: non gira con {@code mvn test} ma con {@code mvn test -Pprestazioni}. Non sostituisce le misure formali della Fase 4; serve a non reintrodurre un
 * piano di esecuzione sbagliato (la ricerca per autore con {@code IN (SELECT ... MATCH ...)} impiegava 6,7 s).
 */
@Tag("prestazioni")
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class RicercaPrestazioniTest {

    private static final int RIPETIZIONI = 20;
    private static final long LIMITE_MS = 1000;

    @Autowired
    private DataSource dataSource;
    @Autowired
    private TitoloService servizio;

    @AfterEach
    void lasciaSchemaVuoto() throws Exception {
        ScriptSql.ricreaSchema(dataSource);
    }

    @Test
    void ilNovantacinquePercentoDelleRicercheStaSottoIlSecondo() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-sintetici");

        Map<String, Supplier<RisultatoRicerca>> ricerche = new LinkedHashMap<>();
        ricerche.put("titolo", () -> cerca(CriterioRicerca.TITOLO, "mistero", null, false, OrdineRicerca.titolo, 0));
        ricerche.put("titolo con termine ignorato", () -> cerca(CriterioRicerca.TITOLO, "la storia mare", null, false, OrdineRicerca.titolo, 0));
        ricerche.put("autore", () -> cerca(CriterioRicerca.AUTORE, "rossi", null, false, OrdineRicerca.titolo, 0));
        ricerche.put("autore, solo disponibili", () -> cerca(CriterioRicerca.AUTORE, "rossi", null, true, OrdineRicerca.titolo, 0));
        ricerche.put("autore, per disponibilita'", () -> cerca(CriterioRicerca.AUTORE, "rossi", null, false, OrdineRicerca.disponibilita, 0));
        ricerche.put("autore, pagina lontana", () -> cerca(CriterioRicerca.AUTORE, "rossi", null, false, OrdineRicerca.anno, 20));
        ricerche.put("autore nome e cognome", () -> cerca(CriterioRicerca.AUTORE, "marco rossi", null, false, OrdineRicerca.titolo, 0));
        ricerche.put("isbn", () -> cerca(CriterioRicerca.ISBN, "9788000000123", null, false, OrdineRicerca.titolo, 0));
        ricerche.put("genere", () -> cerca(CriterioRicerca.GENERE, null, (short) 5, false, OrdineRicerca.titolo, 0));
        ricerche.put("genere per disponibilita'", () -> cerca(CriterioRicerca.GENERE, null, (short) 5, false, OrdineRicerca.disponibilita, 0));
        ricerche.put("titolo, solo disponibili", () -> cerca(CriterioRicerca.TITOLO, "viaggio", null, true, OrdineRicerca.titolo, 0));
        ricerche.put("titolo per disponibilita'", () -> cerca(CriterioRicerca.TITOLO, "viaggio", null, false, OrdineRicerca.disponibilita, 0));

        // i risultati sono quelli attesi sui dati sintetici e non vuoti per caso
        assertThat(ricerche.get("titolo").get().totaleElementi()).isEqualTo(1500);
        assertThat(ricerche.get("autore").get().totaleElementi()).isEqualTo(450);
        assertThat(ricerche.get("isbn").get().totaleElementi()).isEqualTo(1);
        assertThat(ricerche.get("genere").get().totaleElementi()).isEqualTo(900);
        assertThat(ricerche.get("titolo con termine ignorato").get().terminiIgnorati()).containsExactly("la");

        List<String> troppoLente = new ArrayList<>();
        for (Map.Entry<String, Supplier<RisultatoRicerca>> r : ricerche.entrySet()) {
            r.getValue().get(); // riscaldamento
            List<Long> tempi = new ArrayList<>();
            for (int i = 0; i < RIPETIZIONI; i++) {
                long inizio = System.nanoTime();
                r.getValue().get();
                tempi.add((System.nanoTime() - inizio) / 1_000_000);
            }
            Collections.sort(tempi);
            long p95 = tempi.get((int) Math.ceil(RIPETIZIONI * 0.95) - 1);
            System.out.printf("RNF-05 %-30s mediana %4d ms, p95 %4d ms%n", r.getKey(), tempi.get(RIPETIZIONI / 2), p95);
            if (p95 >= LIMITE_MS) {
                troppoLente.add(r.getKey() + " (p95 " + p95 + " ms)");
            }
        }
        assertThat(troppoLente).as("ricerche con il 95° percentile oltre il secondo").isEmpty();
    }

    private RisultatoRicerca cerca(CriterioRicerca criterio, String q, Short genereId, boolean soloDisponibili,
            OrdineRicerca ordine, int pagina) {
        return servizio.cerca(criterio, q, genereId, soloDisponibili, ordine, pagina, 20);
    }
}
