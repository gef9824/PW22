package it.biblioteca.catalogo;

import static it.biblioteca.test.Risposte.stato;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import it.biblioteca.catalogo.entity.Copia;
import it.biblioteca.catalogo.entity.Genere;
import it.biblioteca.catalogo.entity.Titolo;
import it.biblioteca.catalogo.repository.CopiaRepository;
import it.biblioteca.catalogo.repository.GenereRepository;
import it.biblioteca.catalogo.repository.TitoloRepository;
import it.biblioteca.test.ClienteHttp;
import it.biblioteca.test.DatabaseDiTest;
import it.biblioteca.test.Risposte;
import it.biblioteca.test.ScriptSql;

/**
 * V-03, V-06 e V-08 sulle entità del catalogo con il MySQL vero: nomi dei vincoli di unicità e risposta 409 quando
 * più richieste arrivano insieme e superano il controllo anticipato del servizio (la garanzia è l'indice univoco).
 */
@DatabaseDiTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(named = "BIBLIOTECA_TEST_DB_URL", matches = ".+")
class VincoliCatalogoTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private GenereRepository generi;
    @Autowired
    private TitoloRepository titoli;
    @Autowired
    private CopiaRepository copie;

    @BeforeEach
    void prepara() throws Exception {
        ScriptSql.caricaDati(dataSource, "dati-dimostrativi");
    }

    @Test
    void iVincoliDiUnicitaDelCatalogoHannoIlNomeAtteso() {
        assertThatThrownBy(() -> generi.saveAndFlush(new Genere("Narrativa")))
                .isInstanceOf(DataIntegrityViolationException.class).hasMessageContaining("uq_genere_nome");
        assertThatThrownBy(() -> generi.saveAndFlush(new Genere("narrativa")))
                .as("la collation non distingue le maiuscole").hasMessageContaining("uq_genere_nome");

        Genere genere = generi.findAll().get(0);
        titoli.saveAndFlush(new Titolo("9780000000001", "Uno", null, null, genere, java.util.Set.of()));
        assertThatThrownBy(() -> titoli.saveAndFlush(new Titolo("9780000000001", "Due", null, null, genere, java.util.Set.of())))
                .hasMessageContaining("uq_titolo_isbn");
        // più titoli senza ISBN sono ammessi
        titoli.saveAndFlush(new Titolo(null, "Senza isbn A", null, null, genere, java.util.Set.of()));
        titoli.saveAndFlush(new Titolo(null, "Senza isbn B", null, null, genere, java.util.Set.of()));

        Titolo titolo = titoli.findAll().get(0);
        copie.saveAndFlush(new Copia(titolo, "ZZ-1"));
        assertThatThrownBy(() -> copie.saveAndFlush(new Copia(titolo, "zz-1")))
                .as("il codice di inventario non distingue le maiuscole").hasMessageContaining("uq_copia_inventario");
    }

    @Test
    @DisplayName("Più inserimenti simultanei dello stesso ISBN danno un solo 201, gli altri 409")
    void isbnInseritoInContemporaneaUnSolo201() throws Exception {
        ClienteHttp base = new ClienteHttp(mvc);
        assertThat(stato(base.accedi("bruno.santoro@biblioteca.example", "PasswordDemo1"))).isEqualTo(200);
        int genere = jdbc.queryForObject("SELECT id FROM genere LIMIT 1", Integer.class);
        int autore = jdbc.queryForObject("SELECT id FROM autore LIMIT 1", Integer.class);

        for (int giro = 0; giro < 3; giro++) {
            String isbn = "97800000" + String.format("%05d", giro);
            String corpo = "{\"isbn\":\"" + isbn + "\",\"titolo\":\"Concorrenza " + giro + "\",\"genereId\":" + genere
                    + ",\"autoreIds\":[" + autore + "]}";
            List<MvcResult> esiti = inParallelo(8, base, "/api/v1/titoli", corpo);
            long creati = esiti.stream().filter(r -> stato(r) == 201).count();
            long conflitti = esiti.stream().filter(r -> stato(r) == 409).count();
            assertThat(creati).as("giro %d: %s", giro, stati(esiti)).isEqualTo(1);
            assertThat(conflitti).as("giro %d: %s", giro, stati(esiti)).isEqualTo(7);
            for (MvcResult r : esiti) {
                if (stato(r) == 409) {
                    assertThat(Risposte.campo(r, "$.codice")).isEqualTo("ISBN_GIA_PRESENTE");
                }
            }
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM titolo WHERE isbn = ?", Integer.class, isbn)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("Più aggiunte simultanee della stessa copia danno un solo 201, le altre 409")
    void copiaAggiuntaInContemporaneaUnSolo201() throws Exception {
        ClienteHttp base = new ClienteHttp(mvc);
        assertThat(stato(base.accedi("bruno.santoro@biblioteca.example", "PasswordDemo1"))).isEqualTo(200);
        int titolo = jdbc.queryForObject("SELECT id FROM titolo LIMIT 1", Integer.class);

        for (int giro = 0; giro < 3; giro++) {
            String codice = "RACE-" + giro;
            List<MvcResult> esiti = inParallelo(8, base, "/api/v1/titoli/" + titolo + "/copie",
                    "{\"codiceInventario\":\"" + codice + "\"}");
            assertThat(esiti.stream().filter(r -> stato(r) == 201).count()).as(stati(esiti)).isEqualTo(1);
            assertThat(esiti.stream().filter(r -> stato(r) == 409).count()).as(stati(esiti)).isEqualTo(7);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM copia WHERE codice_inventario = ?", Integer.class, codice))
                    .isEqualTo(1);
        }
    }

    private List<MvcResult> inParallelo(int richieste, ClienteHttp base, String url, String corpo) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(richieste);
        CountDownLatch via = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> futuri = new ArrayList<>();
            for (int i = 0; i < richieste; i++) {
                ClienteHttp cliente = new ClienteHttp(mvc);
                cliente.impostaCookie(ClienteHttp.COOKIE_TOKEN, base.cookie(ClienteHttp.COOKIE_TOKEN));
                cliente.impostaCookie(ClienteHttp.COOKIE_XSRF, base.cookie(ClienteHttp.COOKIE_XSRF));
                futuri.add(pool.submit(() -> {
                    via.await();
                    return cliente.post(url, corpo);
                }));
            }
            via.countDown();
            List<MvcResult> esiti = new ArrayList<>();
            for (Future<MvcResult> f : futuri) {
                esiti.add(f.get());
            }
            return esiti;
        } finally {
            pool.shutdownNow();
        }
    }

    private static String stati(List<MvcResult> esiti) {
        return esiti.stream().map(r -> String.valueOf(stato(r))).toList().toString();
    }
}
