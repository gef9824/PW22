package it.biblioteca.reportistica.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Risposte degli indicatori della dashboard: solo numeri aggregati, nessun dato personale. Le percentuali sono
 * arrotondate a una cifra decimale e valgono {@code null} quando il denominatore è zero.
 */
public final class ReportDto {

    private ReportDto() {
    }

    public record UtentiAttivi(LocalDate da, LocalDate a, long utentiAttivi) {
    }

    /** Prestiti iniziati in un mese (KPI 2). */
    public record PrestitiDelMese(String mese, long prestiti) {
    }

    public record PrestitiPerMese(LocalDate da, LocalDate a, List<PrestitiDelMese> mesi) {
    }

    public record PrestitiInRitardo(LocalDate alla, long inRitardo, long prestitiAperti, Double percentuale) {
    }

    /** Occupazione di un tipo di spazio (KPI 4). */
    public record OccupazioneDelTipo(String tipo, long fasceUtilizzate, long fasceDisponibili, Double occupazione) {
    }

    public record Occupazione(LocalDate da, LocalDate a, List<OccupazioneDelTipo> tipi) {
    }

    public record MancataPresentazione(LocalDate da, LocalDate a, long mancate, long utilizzate, Double tasso) {
    }

    /** Un titolo della classifica (KPI 6). */
    public record TitoloPrestato(Integer id, String titolo, long prestiti) {
    }

    public record TitoliPiuPrestati(LocalDate da, LocalDate a, List<TitoloPrestato> titoli) {
    }

    /** Prime attivazioni delle tessere in un mese (KPI 7). */
    public record NuoveDelMese(String mese, long nuove) {
    }

    public record NuoveIscrizioni(LocalDate da, LocalDate a, List<NuoveDelMese> mesi) {
    }
}
