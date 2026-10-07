package it.biblioteca.reportistica;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.LocalDate;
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

import it.biblioteca.reportistica.service.ReportService;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.ScriptSql;

/**
 * Misura dei sette KPI sui dati sintetici (14.000 prestiti, 12.000 prenotazioni, 3.500 tessere) con il periodo piu'
 * lungo ammesso (5 anni). Non c'e' un requisito formale per la dashboard (RNF-05 riguarda la ricerca): si usa lo stesso
 * limite di 1 secondo al 95° percentile come guardia contro piani di esecuzione sbagliati. Etichettata «prestazioni»:
 * gira solo con {@code mvn test -Pprestazioni}.
 */
@Tag("prestazioni")
@DatabaseDiTest
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class ReportPrestazioniTest {

    private static final int RIPETIZIONI = 20;
    private static final long LIMITE_MS = 1000;

    @Autowired
    private DataSource dataSource;
    @Autowired
    private ReportService servizio;
    @Autowired
    private Clock clock;

    @AfterEach
    void lasciaSchemaVuoto() throws Exception {
        ScriptSql.ricreaSchema(dataSource);
    }

    @Test
    void iSetteKpiSuCinqueAnniStannoSottoIlSecondo() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-sintetici");
        LocalDate a = LocalDate.now(clock);
        LocalDate da = a.minusYears(5);

        Map<String, Supplier<Object>> kpi = new LinkedHashMap<>();
        kpi.put("KPI 1 utenti attivi (12 mesi)", servizio::utentiAttivi);
        kpi.put("KPI 2 prestiti per mese (5 anni)", () -> servizio.prestitiPerMese(da, a));
        kpi.put("KPI 3 prestiti in ritardo", servizio::prestitiInRitardo);
        kpi.put("KPI 4 occupazione (5 anni)", () -> servizio.occupazione(da, a));
        kpi.put("KPI 5 mancata presentazione (5 anni)", () -> servizio.mancataPresentazione(da, a));
        kpi.put("KPI 6 titoli piu' prestati (5 anni)", () -> servizio.titoliPiuPrestati(da, a));
        kpi.put("KPI 7 nuove iscrizioni (5 anni)", () -> servizio.nuoveIscrizioni(da, a));

        assertThat(servizio.prestitiPerMese(da, a).mesi()).as("61 mesi, anche quelli senza prestiti").hasSize(61);
        assertThat(servizio.titoliPiuPrestati(da, a).titoli()).hasSize(10);

        List<String> troppoLenti = new ArrayList<>();
        for (Map.Entry<String, Supplier<Object>> k : kpi.entrySet()) {
            k.getValue().get(); // riscaldamento
            List<Long> tempi = new ArrayList<>();
            for (int i = 0; i < RIPETIZIONI; i++) {
                long inizio = System.nanoTime();
                k.getValue().get();
                tempi.add((System.nanoTime() - inizio) / 1_000_000);
            }
            Collections.sort(tempi);
            long p95 = tempi.get((int) Math.ceil(RIPETIZIONI * 0.95) - 1);
            System.out.printf("Report %-38s mediana %4d ms, p95 %4d ms%n", k.getKey(), tempi.get(RIPETIZIONI / 2), p95);
            if (p95 >= LIMITE_MS) {
                troppoLenti.add(k.getKey() + " (p95 " + p95 + " ms)");
            }
        }
        assertThat(troppoLenti).as("KPI con il 95° percentile oltre il secondo").isEmpty();
    }
}
