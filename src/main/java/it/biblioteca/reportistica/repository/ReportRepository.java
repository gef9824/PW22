package it.biblioteca.reportistica.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import it.biblioteca.reportistica.dto.ReportDto.TitoloPrestato;

/**
 * Le query dei sette KPI (2.2, §2.2.7) in SQL nativo di sola lettura: aggregano e non restituiscono mai dati personali.
 * Ogni metodo riceve gia' pronti i confini (date e istanti calcolati dal servizio con il {@code Clock}); i periodi sono
 * {@code [da, a]} con gli estremi inclusi, e per gli istanti {@code [da 00:00, a + 1 giorno 00:00)}.
 */
@Repository
public class ReportRepository {

    private final JdbcClient jdbc;

    public ReportRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** KPI 1: utenti distinti con un prestito iniziato o una prenotazione utilizzata nel periodo. */
    public long utentiAttivi(LocalDate da, LocalDate a) {
        return jdbc.sql("""
                SELECT COUNT(*) FROM (
                  SELECT utente_id FROM prestito WHERE data_inizio BETWEEN :da AND :a
                  UNION
                  SELECT utente_id FROM prenotazione
                   WHERE stato = 'UTILIZZATA' AND inizio_fascia >= :inizio AND inizio_fascia < :fine
                ) AS attivi""")
                .param("da", da).param("a", a).param("inizio", da.atStartOfDay()).param("fine", a.plusDays(1).atStartOfDay())
                .query(Long.class).single();
    }

    /** KPI 2: prestiti iniziati per mese ({@code AAAA-MM}); i mesi senza prestiti non compaiono (li aggiunge il servizio). */
    public Map<String, Long> prestitiPerMese(LocalDate da, LocalDate a) {
        return perMese("""
                SELECT DATE_FORMAT(data_inizio, '%Y-%m') AS mese, COUNT(*) AS n
                  FROM prestito WHERE data_inizio BETWEEN :da AND :a GROUP BY mese ORDER BY mese""", da, a);
    }

    /** KPI 3: prestiti aperti e, fra questi, quelli con la scadenza precedente a {@code oggi} (RB-09). Restituisce {inRitardo, aperti}. */
    public long[] prestitiAperti(LocalDate oggi) {
        return jdbc.sql("SELECT COALESCE(SUM(data_scadenza < :oggi), 0), COUNT(*) FROM prestito WHERE data_restituzione IS NULL")
                .param("oggi", oggi)
                .query((rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }).single();
    }

    /** KPI 4, denominatore: risorse attive per tipo di spazio (anche zero), nell'ordine dei tipi. */
    public Map<String, Long> risorseAttivePerTipo() {
        Map<String, Long> risultato = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT s.tipo, COALESCE(SUM(r.attiva), 0) FROM spazio s LEFT JOIN risorsa r ON r.spazio_id = s.id
                 GROUP BY s.tipo ORDER BY s.tipo""")
                .query((rs, n) -> risultato.put(rs.getString(1), rs.getLong(2))).list();
        return risultato;
    }

    /**
     * KPI 4, numeratore: prenotazioni utilizzate per tipo di spazio nel periodo, solo di fasce concluse
     * ({@code inizio_fascia <= limite}, con {@code limite = ora - 1 ora}).
     */
    public Map<String, Long> fasceUtilizzatePerTipo(LocalDate da, LocalDate a, LocalDateTime limite) {
        Map<String, Long> risultato = new LinkedHashMap<>();
        jdbc.sql("""
                SELECT s.tipo, COUNT(*) FROM prenotazione p JOIN risorsa r ON r.id = p.risorsa_id JOIN spazio s ON s.id = r.spazio_id
                 WHERE p.stato = 'UTILIZZATA' AND p.inizio_fascia >= :inizio AND p.inizio_fascia < :fine AND p.inizio_fascia <= :limite
                 GROUP BY s.tipo""")
                .param("inizio", da.atStartOfDay()).param("fine", a.plusDays(1).atStartOfDay()).param("limite", limite)
                .query((rs, n) -> risultato.put(rs.getString(1), rs.getLong(2))).list();
        return risultato;
    }

    /** KPI 5: prenotazioni concluse nel periodo. Restituisce {mancate, utilizzate}. */
    public long[] prenotazioniConcluse(LocalDate da, LocalDate a) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(stato = 'MANCATA_PRESENTAZIONE'), 0), COALESCE(SUM(stato = 'UTILIZZATA'), 0)
                  FROM prenotazione
                 WHERE stato IN ('UTILIZZATA', 'MANCATA_PRESENTAZIONE') AND inizio_fascia >= :inizio AND inizio_fascia < :fine""")
                .param("inizio", da.atStartOfDay()).param("fine", a.plusDays(1).atStartOfDay())
                .query((rs, n) -> new long[] { rs.getLong(1), rs.getLong(2) }).single();
    }

    /** KPI 6: i primi {@code quanti} titoli per numero di prestiti iniziati nel periodo; a parita' per titolo alfabetico. */
    public List<TitoloPrestato> titoliPiuPrestati(LocalDate da, LocalDate a, int quanti) {
        return jdbc.sql("""
                SELECT t.id, t.titolo, COUNT(*) AS prestiti
                  FROM prestito p JOIN copia c ON c.id = p.copia_id JOIN titolo t ON t.id = c.titolo_id
                 WHERE p.data_inizio BETWEEN :da AND :a
                 GROUP BY t.id, t.titolo ORDER BY prestiti DESC, t.titolo, t.id LIMIT :quanti""")
                .param("da", da).param("a", a).param("quanti", quanti)
                .query((rs, n) -> new TitoloPrestato(rs.getInt(1), rs.getString(2), rs.getLong(3))).list();
    }

    /** KPI 7: prime attivazioni delle tessere per mese; i rinnovi non contano. */
    public Map<String, Long> nuoveIscrizioniPerMese(LocalDate da, LocalDate a) {
        return perMese("""
                SELECT DATE_FORMAT(data_prima_attivazione, '%Y-%m') AS mese, COUNT(*) AS n
                  FROM tessera WHERE data_prima_attivazione BETWEEN :da AND :a GROUP BY mese ORDER BY mese""", da, a);
    }

    private Map<String, Long> perMese(String sql, LocalDate da, LocalDate a) {
        Map<String, Long> risultato = new LinkedHashMap<>();
        jdbc.sql(sql).param("da", da).param("a", a).query((rs, n) -> risultato.put(rs.getString(1), rs.getLong(2))).list();
        return risultato;
    }
}
