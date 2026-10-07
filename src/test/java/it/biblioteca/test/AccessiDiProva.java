package it.biblioteca.test;

import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import it.biblioteca.sicurezza.service.ServizioToken;
import it.biblioteca.tesseramento.entity.NomeRuolo;

/**
 * Entra come un utente dei dati dimostrativi emettendo direttamente il token (come farebbe l'accesso) con l'orologio
 * attuale: cosi' un test che sposta il {@link ClockDiProva} ottiene un token valido in quell'istante, senza ripetere
 * l'accesso (e il suo BCrypt) ogni volta.
 */
public final class AccessiDiProva {

    /** Hash BCrypt di una password casuale mai nota a nessuno: gli utenti di prova si usano con il token, non con la password. */
    private static final String HASH_CASUALE = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder()
            .encode(java.util.UUID.randomUUID().toString());

    private AccessiDiProva() {
    }

    public static ClienteHttp come(MockMvc mvc, JdbcTemplate jdbc, ServizioToken servizioToken, String cognome) {
        Integer id = jdbc.queryForObject("SELECT id FROM utente WHERE cognome = ?", Integer.class, cognome);
        return comeId(mvc, jdbc, servizioToken, id);
    }

    public static ClienteHttp comeId(MockMvc mvc, JdbcTemplate jdbc, ServizioToken servizioToken, int utenteId) {
        List<NomeRuolo> ruoli = jdbc.queryForList("SELECT r.nome FROM utente_ruolo ur JOIN ruolo r ON r.id = ur.ruolo_id "
                + "WHERE ur.utente_id = ?", String.class, utenteId).stream().map(NomeRuolo::valueOf).toList();
        return ClienteHttp.conToken(mvc, servizioToken.emetti(utenteId, ruoli, false));
    }

    /** Crea un utente (senza bisogno di altri utenti nel database) con ruolo UTENTE e tessera attiva da 10 giorni; restituisce l'identificativo. */
    public static int creaUtenteConTessera(JdbcTemplate jdbc, String sigla) {
        String hash = HASH_CASUALE;
        jdbc.update("INSERT INTO utente (nome, cognome, data_nascita, codice_fiscale, email, password_hash) "
                + "VALUES (?, ?, '1990-01-01', ?, ?, ?)", "Prova", "Prova" + sigla, "PROVA" + String.format("%011d", Math.abs(sigla.hashCode()) % 100000000000L),
                "prova" + sigla + "@utenti.example", hash);
        Integer id = jdbc.queryForObject("SELECT id FROM utente WHERE email = ?", Integer.class, "prova" + sigla + "@utenti.example");
        jdbc.update("INSERT INTO utente_ruolo (utente_id, ruolo_id) SELECT ?, id FROM ruolo WHERE nome = 'UTENTE'", id);
        jdbc.update("INSERT INTO tessera (utente_id, stato, data_prima_attivazione, data_inizio_validita) "
                + "VALUES (?, 'ATTIVA', DATE_SUB(CURDATE(), INTERVAL 10 DAY), DATE_SUB(CURDATE(), INTERVAL 10 DAY))", id);
        return id;
    }
}
