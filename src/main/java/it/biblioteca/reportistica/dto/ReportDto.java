package it.biblioteca.reportistica.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * Risposte di EP-51…EP-57 (2.4, §2.4.4.7): solo numeri aggregati, nessun dato personale (RNF-04). Le percentuali sono
 * arrotondate a una cifra decimale e valgono {@code null} quando il denominatore e' zero.
 */
public final class ReportDto {

    private ReportDto() {
    }

    /** EP-51. */
    public record UtentiAttivi(LocalDate da, LocalDate a, long utentiAttivi) {
    }

    /** Una voce mensile di EP-52. */
    public record PrestitiDelMese(String mese, long prestiti) {
    }

    /** EP-52. */
    public record PrestitiPerMese(LocalDate da, LocalDate a, List<PrestitiDelMese> mesi) {
    }

    /** EP-53. */
    public record PrestitiInRitardo(LocalDate alla, long inRitardo, long prestitiAperti, Double percentuale) {
    }

    /** Una riga di EP-54. */
    public record OccupazioneDelTipo(String tipo, long fasceUtilizzate, long fasceDisponibili, Double occupazione) {
    }

    /** EP-54. */
    public record Occupazione(LocalDate da, LocalDate a, List<OccupazioneDelTipo> tipi) {
    }

    /** EP-55. */
    public record MancataPresentazione(LocalDate da, LocalDate a, long mancate, long utilizzate, Double tasso) {
    }

    /** Una riga di EP-56. */
    public record TitoloPrestato(Integer id, String titolo, long prestiti) {
    }

    /** EP-56. */
    public record TitoliPiuPrestati(LocalDate da, LocalDate a, List<TitoloPrestato> titoli) {
    }

    /** Una voce mensile di EP-57. */
    public record NuoveDelMese(String mese, long nuove) {
    }

    /** EP-57. */
    public record NuoveIscrizioni(LocalDate da, LocalDate a, List<NuoveDelMese> mesi) {
    }
}
