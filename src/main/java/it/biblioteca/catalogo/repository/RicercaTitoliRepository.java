package it.biblioteca.catalogo.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import it.biblioteca.catalogo.dto.CriterioRicerca;
import it.biblioteca.catalogo.dto.OrdineRicerca;

/**
 * Ricerca nel catalogo (EP-20): SQL composto solo da frammenti fissi, i valori dell'utente passano sempre come
 * parametri. Restituisce gli id dei titoli della pagina nell'ordine richiesto e il totale; i dati dei titoli si
 * leggono poi con {@link TitoloRepository}.
 */
@Repository
public class RicercaTitoliRepository {

    /** Copie disponibili di un titolo (Q-03) come espressione, per filtro e ordinamento. */
    private static final String DISPONIBILI = "(SELECT COUNT(*) FROM copia c WHERE c.titolo_id = t.id AND NOT c.ritirata "
            + "AND NOT EXISTS (SELECT 1 FROM prestito p WHERE p.copia_id = c.id AND p.data_restituzione IS NULL))";

    /**
     * @param booleano espressione {@code +a* +b*} per TITOLO e AUTORE (gia' preparata da {@code TerminiDiRicerca})
     * @param isbn ISBN normalizzato di 13 cifre per il criterio ISBN
     */
    public record Filtro(CriterioRicerca criterio, String booleano, String isbn, Short genereId,
            boolean soloDisponibili, OrdineRicerca ordine) {
    }

    public record IdTrovati(List<Integer> ids, long totale) {
    }

    private final JdbcClient jdbc;

    public RicercaTitoliRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public IdTrovati cerca(Filtro filtro, int pagina, int dimensione) {
        String da = " FROM titolo t";
        StringBuilder dove = new StringBuilder(" WHERE 1 = 1");
        Map<String, Object> parametri = new HashMap<>();
        switch (filtro.criterio()) {
            case TITOLO -> {
                dove.append(" AND MATCH(t.titolo) AGAINST (:testo IN BOOLEAN MODE)");
                parametri.put("testo", filtro.booleano());
            }
            case AUTORE -> {
                // Tabella derivata e non "t.id IN (SELECT ... MATCH ...)": con 18.000 titoli e 7.000 autori il piano di
                // MySQL per la forma IN con ordinamento e LIMIT impiegava 6,7 s, la derivata 3 ms (misura del passo 3.4).
                da = " FROM titolo t JOIN (SELECT DISTINCT ta.titolo_id FROM autore a "
                        + "JOIN titolo_autore ta ON ta.autore_id = a.id "
                        + "WHERE MATCH(a.cognome, a.nome) AGAINST (:testo IN BOOLEAN MODE)) m ON m.titolo_id = t.id";
                parametri.put("testo", filtro.booleano());
            }
            case ISBN -> {
                dove.append(" AND t.isbn = :isbn");
                parametri.put("isbn", filtro.isbn());
            }
            case GENERE -> {
                // il genere e' il criterio: il filtro sotto basta
            }
        }
        if (filtro.genereId() != null) {
            dove.append(" AND t.genere_id = :genereId");
            parametri.put("genereId", filtro.genereId());
        }
        if (filtro.soloDisponibili()) {
            dove.append(" AND ").append(DISPONIBILI).append(" > 0");
        }

        String ordine = switch (filtro.ordine()) {
            case titolo -> " ORDER BY t.titolo, t.id";
            case anno -> " ORDER BY t.anno_pubblicazione IS NULL, t.anno_pubblicazione DESC, t.titolo, t.id";
            case disponibilita -> " ORDER BY " + DISPONIBILI + " DESC, t.titolo, t.id";
        };

        long totale = jdbc.sql("SELECT COUNT(*)" + da + dove).params(parametri).query(Long.class).single();
        parametri.put("limite", dimensione);
        parametri.put("scarto", (long) pagina * dimensione);
        List<Integer> ids = jdbc.sql("SELECT t.id" + da + dove + ordine + " LIMIT :limite OFFSET :scarto")
                .params(parametri).query(Integer.class).list();
        return new IdTrovati(ids, totale);
    }
}
