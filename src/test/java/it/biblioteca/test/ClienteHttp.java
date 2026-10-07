package it.biblioteca.test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import jakarta.servlet.http.Cookie;

/**
 * Un "browser" per i test: conserva i cookie come fa il browser (token e XSRF-TOKEN) e, come il JavaScript
 * dell'applicazione, rinvia il valore di XSRF-TOKEN nell'intestazione X-XSRF-TOKEN su POST e PUT.
 */
public class ClienteHttp {

    public static final String COOKIE_XSRF = "XSRF-TOKEN";
    public static final String COOKIE_TOKEN = "BIBLIOTECA_TOKEN";

    private final MockMvc mvc;
    private final Map<String, String> cookie = new LinkedHashMap<>();
    private boolean inviaCsrf = true;
    private String csrfForzato;

    public ClienteHttp(MockMvc mvc) {
        this.mvc = mvc;
    }

    /** Nuova istanza senza cookie (un altro browser). */
    public ClienteHttp nuovo() {
        return new ClienteHttp(mvc);
    }

    /** I POST e i PUT seguenti non inviano X-XSRF-TOKEN (e' il caso "token CSRF mancante"). */
    public ClienteHttp senzaCsrf() {
        this.inviaCsrf = false;
        return this;
    }

    public ClienteHttp conCsrfErrato(String valore) {
        this.inviaCsrf = true;
        this.csrfForzato = valore;
        return this;
    }

    public ClienteHttp conCsrf() {
        this.inviaCsrf = true;
        this.csrfForzato = null;
        return this;
    }

    /**
     * Un cliente gia' "entrato" con un token emesso direttamente (senza passare dall'accesso e dal suo BCrypt): serve ai
     * test di concorrenza con molti utenti. Il cookie XSRF-TOKEN vale quanto l'intestazione che il cliente rinvia.
     */
    public static ClienteHttp conToken(MockMvc mvc, String token) {
        ClienteHttp c = new ClienteHttp(mvc);
        c.impostaCookie(COOKIE_TOKEN, token);
        c.impostaCookie(COOKIE_XSRF, "xsrf-di-prova");
        return c;
    }

    public String cookie(String nome) {
        return cookie.get(nome);
    }

    public void impostaCookie(String nome, String valore) {
        cookie.put(nome, valore);
    }

    public void dimenticaCookie(String nome) {
        cookie.remove(nome);
    }

    public MvcResult get(String url) throws Exception {
        return esegui(MockMvcRequestBuilders.get(url), true);
    }

    public MvcResult post(String url, String json) throws Exception {
        return esegui(MockMvcRequestBuilders.post(url).contentType(MediaType.APPLICATION_JSON).content(json), false);
    }

    public MvcResult post(String url) throws Exception {
        return esegui(MockMvcRequestBuilders.post(url), false);
    }

    public MvcResult put(String url, String json) throws Exception {
        return esegui(MockMvcRequestBuilders.put(url).contentType(MediaType.APPLICATION_JSON).content(json), false);
    }

    /** Come la prima visita del browser: una pagina pubblica che porta con se' il cookie XSRF-TOKEN. */
    public ClienteHttp visitaPaginaPubblica() throws Exception {
        get("/accesso");
        return this;
    }

    public MvcResult accedi(String email, String password) throws Exception {
        if (cookie(COOKIE_XSRF) == null) {
            visitaPaginaPubblica();
        }
        return post("/api/v1/autenticazione/accesso",
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
    }

    private MvcResult esegui(MockHttpServletRequestBuilder richiesta, boolean metodoGet) throws Exception {
        if (!cookie.isEmpty()) {
            richiesta.cookie(cookie.entrySet().stream().map(e -> new Cookie(e.getKey(), e.getValue()))
                    .toArray(Cookie[]::new));
        }
        if (inviaCsrf && !metodoGet) {
            String xsrf = csrfForzato != null ? csrfForzato : cookie.get(COOKIE_XSRF);
            if (xsrf != null) {
                richiesta.header("X-XSRF-TOKEN", xsrf);
            }
        }
        MvcResult esito = mvc.perform(richiesta).andReturn();
        aggiornaCookie(esito.getResponse().getHeaders("Set-Cookie"));
        return esito;
    }

    private void aggiornaCookie(List<String> intestazioni) {
        for (String riga : intestazioni) {
            String[] parti = riga.split(";");
            String[] coppia = parti[0].split("=", 2);
            String nome = coppia[0].trim();
            String valore = coppia.length > 1 ? coppia[1] : "";
            boolean scaduto = riga.toLowerCase().contains("max-age=0") || valore.isEmpty();
            if (scaduto) {
                cookie.remove(nome);
            } else {
                cookie.put(nome, valore);
            }
        }
    }
}
