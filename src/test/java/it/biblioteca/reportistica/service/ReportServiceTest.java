package it.biblioteca.reportistica.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import it.biblioteca.comune.exception.RichiestaNonValidaException;

/** Calendario delle fasce (KPI 4), arrotondamento delle percentuali e regole del periodo, senza database. */
class ReportServiceTest {

    private static final ZoneId FUSO = ZoneId.of("Europe/Rome");
    // giovedi' 15 ottobre 2026, 10:30
    private static final LocalDateTime ORA = LocalDateTime.of(2026, 10, 15, 10, 30);
    private final ReportService servizio = new ReportService(null,
            Clock.fixed(ORA.atZone(FUSO).toInstant(), FUSO));

    @Test
    void ognigiornoHaDieciFasceMaLaDomenicaNeHaZero() {
        // da lunedi' 12 a sabato 17 ottobre, in una data successiva: 6 giorni × 10
        LocalDateTime dopo = LocalDateTime.of(2026, 11, 1, 0, 0);
        assertThat(ReportService.fasceConcluse(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 17), dopo)).isEqualTo(60);
        // con la domenica in mezzo: lunedi' 12 … lunedi' 19 = 7 giorni di apertura
        assertThat(ReportService.fasceConcluse(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 10, 19), dopo)).isEqualTo(70);
        assertThat(ReportService.fasceConcluse(LocalDate.of(2026, 10, 18), LocalDate.of(2026, 10, 18), dopo)).as("solo domenica").isZero();
    }

    @Test
    void siContanoSoloLeFasceGiaFinite() {
        LocalDate oggi = ORA.toLocalDate();
        // alle 10:30 e' finita la fascia 9:00-10:00; quella delle 10:00 finisce alle 11:00
        assertThat(ReportService.fasceConcluse(oggi, oggi, ORA)).isEqualTo(1);
        assertThat(ReportService.fasceConcluse(oggi, oggi, oggi.atTime(10, 0))).as("alle 10:00 in punto: finita").isEqualTo(1);
        assertThat(ReportService.fasceConcluse(oggi, oggi, oggi.atTime(9, 59, 59))).isZero();
        assertThat(ReportService.fasceConcluse(oggi, oggi, oggi.atTime(19, 0))).as("dopo le 19:00 tutte e dieci").isEqualTo(10);
        assertThat(ReportService.fasceConcluse(oggi, oggi, oggi.atTime(23, 59))).isEqualTo(10);
        // giorni futuri: nessuna
        assertThat(ReportService.fasceConcluse(oggi.plusDays(1), oggi.plusDays(3), ORA)).isZero();
        // ieri per intero piu' le prime di oggi
        assertThat(ReportService.fasceConcluse(oggi.minusDays(1), oggi, ORA)).isEqualTo(11);
    }

    @Test
    void ilCalendarioRegge_unPeriodoDiCinqueAnniSenzaIlLimiteDiRicorsione() {
        LocalDate da = LocalDate.of(2021, 10, 15);
        long n = ReportService.fasceConcluse(da, LocalDate.of(2026, 10, 15), ORA);
        // oltre 1.800 giorni di calendario (la CTE di MySQL si fermerebbe a 1.000 passi): circa 313 giorni di apertura l'anno
        assertThat(n).isBetween(15_000L, 16_000L);
    }

    @Test
    void lePercentualiHannoUnaCifraEMezzoVersoLAlto() {
        assertThat(ReportService.percentuale(1, 3)).isEqualTo(33.3);
        assertThat(ReportService.percentuale(2, 3)).isEqualTo(66.7);
        assertThat(ReportService.percentuale(4, 62)).as("6,4516").isEqualTo(6.5);
        assertThat(ReportService.percentuale(1, 8)).as("12,5").isEqualTo(12.5);
        assertThat(ReportService.percentuale(1, 16)).as("6,25 -> 6,3").isEqualTo(6.3);
        assertThat(ReportService.percentuale(5, 5)).isEqualTo(100.0);
        assertThat(ReportService.percentuale(0, 7)).isEqualTo(0.0);
        assertThat(ReportService.percentuale(0, 0)).isNull();
        assertThat(ReportService.percentuale(23, 412)).as("5,58").isEqualTo(5.6);
    }

    @Test
    void ilPeriodoPredefinitoSonoDodiciMesiFinoAOggi() {
        assertThat(servizio.periodo(null, null)).isEqualTo(new ReportService.Periodo(LocalDate.of(2025, 10, 15), LocalDate.of(2026, 10, 15)));
        assertThat(servizio.periodo(LocalDate.of(2026, 1, 1), null).a()).isEqualTo(LocalDate.of(2026, 10, 15));
        assertThat(servizio.periodo(null, LocalDate.of(2026, 3, 31)).da()).isEqualTo(LocalDate.of(2025, 3, 31));
        assertThat(servizio.periodo(LocalDate.of(2026, 5, 5), LocalDate.of(2026, 5, 5))).as("un solo giorno").isNotNull();
    }

    @Test
    void ilPeriodoNonSiInvertENonSuperaCinqueAnni() {
        assertThatThrownBy(() -> servizio.periodo(LocalDate.of(2026, 5, 6), LocalDate.of(2026, 5, 5)))
                .isInstanceOf(RichiestaNonValidaException.class);
        LocalDate da = LocalDate.of(2021, 10, 15);
        assertThat(servizio.periodo(da, da.plusYears(5))).as("esattamente 5 anni").isNotNull();
        assertThatThrownBy(() -> servizio.periodo(da, da.plusYears(5).plusDays(1))).isInstanceOf(RichiestaNonValidaException.class)
                .hasMessageContaining("5 anni");
    }
}
