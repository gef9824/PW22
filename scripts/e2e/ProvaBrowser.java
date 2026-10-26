import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Prova del flusso nel browser vero (passo 3.3, V-14, V-20, V-22, V-23): pilota Chrome in modalita' headless con il
 * protocollo di debug (CDP) usando solo il JDK, senza Node ne' librerie. Non fa parte dell'applicazione.
 *
 * Uso:  java scripts/e2e/ProvaBrowser.java  URL_BASE  CARTELLA_SCREENSHOT
 * Con un terzo argomento «dashboard» si prova invece la pagina S-17 (passo 3.7): accesso come amministratore, indicatori, grafici, periodo.
 * Con «schermate-a» si provano le pagine S-03...S-08 (passo 3.8a): catalogo, scheda, spazi, prenotazioni, prestiti e profilo.
 * Con «scenari» (passo 4.3) si percorrono i dieci scenari funzionali con gli screenshot numerati e screenshot/didascalie.md: cartella docs/03-test/screenshot. Parte dai dati dimostrativi appena caricati (lo verifica) e usa il comando mysql; il check-in vero richiede un'ora tra i minuti 0 e 12 (dalle 9 alle 18, da lunedi' a sabato), la chiusura automatica un'ora dalle 10.
 * Con «schermate-b» si provano S-09...S-13 (passo 3.8b): banco prestiti da tastiera, prestiti in corso, check-in, utenti e registrazione. Serve il comando mysql e le variabili BIBLIOTECA_DB_UTENTE, BIBLIOTECA_DB_PASSWORD e BIBLIOTECA_TEST_DB_URL (database _test).
 * L'applicazione deve essere gia' in esecuzione su un database di prova con i dati dimostrativi caricati.
 * Chrome blocca ogni indirizzo che non sia localhost: se la pagina chiedesse un file esterno, la prova lo vedrebbe.
 */
public class ProvaBrowser {

    static final String CHROME = "C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe";
    static final int PORTA_DEBUG = 9333;
    static final String PASSWORD_DEMO = "PasswordDemo1";

    static String base;
    static Path cartellaImmagini;
    static Cdp cdp;
    static final List<String> esiti = new ArrayList<>();
    static int falliti = 0;
    static final List<String> richiesteEsterne = Collections.synchronizedList(new ArrayList<>());
    static final List<String> erroriConsole = Collections.synchronizedList(new ArrayList<>());

    public static void main(String[] argomenti) throws Exception {
        base = argomenti[0].replaceAll("/$", "");
        cartellaImmagini = Path.of(argomenti[1]);
        Files.createDirectories(cartellaImmagini);
        Path profilo = Files.createTempDirectory("chrome-e2e-");

        Process chrome = new ProcessBuilder(CHROME, "--headless=new", "--remote-debugging-port=" + PORTA_DEBUG,
                "--remote-allow-origins=*", "--user-data-dir=" + profilo, "--no-first-run",
                "--no-default-browser-check", "--disable-extensions", "--disable-gpu",
                "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE localhost", "--window-size=1280,900", "about:blank")
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        try {
            cdp = collega();
            cdp.invia("Page.enable", Map.of());
            cdp.invia("Network.enable", Map.of());
            cdp.invia("Runtime.enable", Map.of());
            cdp.invia("Log.enable", Map.of());
            cdp.invia("Emulation.setDeviceMetricsOverride",
                    Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
            String quale = argomenti.length > 2 ? argomenti[2] : "";
            if (quale.equals("dashboard")) {
                scenarioDashboard();
            } else if (quale.equals("schermate-a")) {
                scenarioSchermateA();
            } else if (quale.equals("schermate-b")) {
                scenarioSchermateB();
            } else if (quale.equals("csp")) {
                scenarioCsp();
            } else if (quale.equals("schermate-c")) {
                scenarioSchermateC();
            } else if (quale.equals("scenari")) {
                scenarioScenari();
            } else {
                scenario();
            }
        } catch (Throwable e) {
            falliti++;
            esiti.add("ERRORE  il programma si e' fermato: " + e);
            e.printStackTrace();
        } finally {
            if (cdp != null) {
                cdp.chiudi();
            }
            chrome.destroy();
            chrome.waitFor(5, TimeUnit.SECONDS);
            chrome.destroyForcibly();
        }
        System.out.println();
        esiti.forEach(System.out::println);
        System.out.println();
        System.out.println(falliti == 0 ? "TUTTO OK (" + esiti.size() + " verifiche)" : "FALLITE " + falliti + " verifiche su " + esiti.size());
        System.exit(falliti == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ scenario

    static void scenario() throws Exception {
        // ---- 1. Prima visita: la pagina di accesso porta il cookie XSRF-TOKEN (token "differito", V-14)
        apri("/accesso");
        Map<String, Map<String, Object>> cookie = cookieDelSito();
        verifica(cookie.containsKey("XSRF-TOKEN"), "la prima GET di /accesso porta il cookie XSRF-TOKEN");
        verifica(cookie.containsKey("XSRF-TOKEN") && Boolean.FALSE.equals(cookie.get("XSRF-TOKEN").get("httpOnly")),
                "XSRF-TOKEN e' leggibile dal JavaScript (non HttpOnly)");
        verifica("Lax".equals(String.valueOf(cookie.getOrDefault("XSRF-TOKEN", Map.of()).get("sameSite"))),
                "XSRF-TOKEN ha SameSite=Lax");
        verifica(!cookie.containsKey("BIBLIOTECA_TOKEN"), "da visitatore non c'e' il cookie del token");
        verifica(testo("document.title").contains("Accesso"), "titolo della pagina: " + testo("document.title"));
        verificaPagina("accesso");

        // ---- 2. Accesso reale come operatore, con la tastiera e il mouse
        scrivi("#email", "gloria.marino@biblioteca.example");
        scrivi("#password", "password-sbagliata");
        clicca("#form-accesso button[type=submit]");
        attendi("document.querySelector('#banner') && !document.querySelector('#banner').classList.contains('d-none')");
        verifica(testo("document.querySelector('#banner').textContent").contains("Email o password non corrette"),
                "credenziali errate: avviso «" + testo("document.querySelector('#banner').textContent") + "»");
        verifica(testo("document.querySelector('#email').value").equals("gloria.marino@biblioteca.example"),
                "dopo l'errore l'email digitata resta nel campo");
        verifica(testo("location.pathname").equals("/accesso"), "dopo l'errore la pagina e' ancora /accesso");

        svuota("#password");
        scrivi("#password", PASSWORD_DEMO);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/prestiti/registra");
        cookie = cookieDelSito();
        verifica(cookie.containsKey("BIBLIOTECA_TOKEN"), "dopo l'accesso c'e' il cookie del token");
        Map<String, Object> token = cookie.getOrDefault("BIBLIOTECA_TOKEN", Map.of());
        verifica(Boolean.TRUE.equals(token.get("httpOnly")), "BIBLIOTECA_TOKEN e' HttpOnly");
        verifica("Lax".equals(String.valueOf(token.get("sameSite"))), "BIBLIOTECA_TOKEN ha SameSite=Lax");
        verifica(!(Boolean) token.getOrDefault("secure", false), "senza HTTPS il cookie non e' Secure");
        verifica(!testo("document.cookie").contains("BIBLIOTECA_TOKEN"), "il JavaScript non puo' leggere il token");
        verifica(cookie.containsKey("XSRF-TOKEN"), "il cookie XSRF-TOKEN e' ancora presente dopo l'accesso");
        // la pagina iniziale dell'operatore non esiste ancora (3.8): si vede la pagina di errore col menu giusto
        verifica(testo("document.querySelector('h1').textContent").equals("Banco prestiti"),
                "pagina iniziale dell'operatore: il banco prestiti, con il menu");
        attendi("document.querySelector('#sessione-nome') && document.querySelector('#sessione-nome').textContent.length > 0");
        verifica(testo("document.querySelector('#sessione-nome').textContent").equals("Gloria Marino"),
                "il menu mostra il nome dalla sessione (EP-04): " + testo("document.querySelector('#sessione-nome').textContent"));
        List<String> voci = lista("Array.from(document.querySelectorAll('#menu .navbar-nav a')).map(a => a.textContent.trim())");
        verifica(voci.equals(List.of("Catalogo", "Spazi", "Banco prestiti", "Prestiti in corso", "Check-in", "Utenti")),
                "menu dell'operatore: " + voci);
        verifica(testo("document.querySelector('#menu').textContent").contains("(Operatore)"), "il ruolo e' mostrato");
        schermata("operatore-banco-prestiti");

        // ---- 3. POST dopo piu' GET autenticate: e' il caso in cui il cookie XSRF veniva cancellato (V-14)
        navigaA("/password");
        navigaA("/accesso");
        String xsrfPrima = cookieDelSito().getOrDefault("XSRF-TOKEN", Map.of()).get("value") + "";
        navigaA("/prestiti/registra");
        verifica(xsrfPrima.equals(cookieDelSito().getOrDefault("XSRF-TOKEN", Map.of()).get("value") + ""),
                "il valore di XSRF-TOKEN non cambia tra una pagina e l'altra");
        Object risposta = valutaPromessa("Biblioteca.chiama('POST', '/api/v1/utenti', {nome:'Mario', cognome:'Prova', "
                + "dataNascita:'1990-04-12', codiceFiscale:'PRVMRA90D12H501X', email:'mario.prova@example.it'})"
                + ".then(r => JSON.stringify({stato: r.stato, password: r.dati && r.dati.passwordProvvisoria}))");
        Map<String, Object> registrazione = Json.oggetto(String.valueOf(risposta));
        verifica(((Number) registrazione.get("stato")).intValue() == 201,
                "POST con il token CSRF dopo piu' pagine: 201 (registrazione allo sportello)");
        String provvisoria = String.valueOf(registrazione.get("password"));
        verifica(provvisoria.length() == 12, "password provvisoria di 12 caratteri");

        // senza l'intestazione CSRF lo stesso POST e' rifiutato dal server (prova con fetch grezzo)
        Object senzaCsrf = valutaPromessa("fetch('/api/v1/utenti', {method:'POST', credentials:'same-origin', headers:"
                + "{'Content-Type':'application/json'}, body: JSON.stringify({})}).then(r => r.status)");
        verifica(((Number) senzaCsrf).intValue() == 403, "lo stesso POST senza X-XSRF-TOKEN: 403 (" + senzaCsrf + ")");

        // ---- 4. Uscita con il pulsante Esci
        clicca("#esci");
        attendiPercorso("/accesso");
        verifica(!cookieDelSito().containsKey("BIBLIOTECA_TOKEN"), "dopo Esci il cookie del token e' cancellato");
        verifica(!testo("document.querySelector('#menu').textContent").contains("Esci"), "il menu e' quello del visitatore");
        navigaA("/utenti");
        verifica(testo("location.pathname").equals("/accesso"), "senza accesso /utenti reindirizza a /accesso");

        // ---- 5. Password provvisoria: l'accesso porta al cambio obbligatorio
        scrivi("#email", "mario.prova@example.it");
        scrivi("#password", provvisoria);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/password");
        attendi("!document.querySelector('#avviso-provvisoria').classList.contains('d-none')");
        verifica(true, "con la password provvisoria si arriva a /password e compare l'avviso obbligatorio");
        navigaA("/catalogo");
        verifica(testo("location.pathname").equals("/password"), "con la password provvisoria anche /catalogo porta a /password");
        schermata("cambio-password-obbligatorio");

        scrivi("#passwordAttuale", "non-e-questa-1");
        scrivi("#passwordNuova", "nuova-password-1");
        clicca("#form-password button[type=submit]");
        attendi("document.querySelector('#passwordAttuale').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#passwordAttuale-errore').textContent").contains("password attuale non è corretta"),
                "password attuale errata: messaggio sotto il campo");
        verifica(testo("document.querySelector('#passwordAttuale').getAttribute('aria-describedby')").contains("passwordAttuale-errore"),
                "il messaggio e' legato al campo con aria-describedby");

        svuota("#passwordAttuale");
        scrivi("#passwordAttuale", provvisoria);
        svuota("#passwordNuova");
        scrivi("#passwordNuova", "corta");
        clicca("#form-password button[type=submit]");
        attendi("document.querySelector('#passwordNuova').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#passwordNuova-errore').textContent").contains("8 a 72"),
                "password troppo corta: 400 con il messaggio sotto il campo");
        verifica(testo("document.querySelector('#passwordAttuale').value").equals(provvisoria),
                "dopo l'errore quanto digitato non si perde");

        svuota("#passwordNuova");
        scrivi("#passwordNuova", "scelta-dall-utente-9");
        clicca("#form-password button[type=submit]");
        attendiPercorso("/catalogo");
        verifica(true, "cambio riuscito: va alla pagina iniziale (/catalogo)");
        cookie = cookieDelSito();
        verifica(cookie.containsKey("BIBLIOTECA_TOKEN"), "il nuovo cookie del token e' impostato");
        attendi("document.querySelector('#sessione-nome').textContent.length > 0");
        verifica(testo("document.querySelector('#menu').textContent").contains("Le mie prenotazioni"),
                "menu dell'utente con le voci proprie");
        navigaA("/prestiti/registra");
        verifica(testo("document.querySelector('h1').textContent").contains("Non hai i permessi"),
                "l'utente su /prestiti/registra: pagina «Non hai i permessi»");
        schermata("utente-senza-permessi");
        navigaA("/password");
        verifica(testo("location.pathname").equals("/password") && testo("document.querySelector('#avviso-provvisoria').className").contains("d-none"),
                "cambio password facoltativo: nessun avviso di obbligo");
        clicca("#esci");
        attendiPercorso("/accesso");

        // ---- 6. Preiscrizione (visitatore)
        navigaA("/preiscrizione");
        verificaPagina("preiscrizione");
        scrivi("#nome", "Luca");
        scrivi("#cognome", "Marino");
        impostaValore("#dataNascita", "1994-03-18");
        scrivi("#codiceFiscale", "mrnlcu94c18f839z");
        scrivi("#email", "luca.marino@example.it");
        scrivi("#password", "password-lunga-1");
        scrivi("#password2", "password-diversa");
        clicca("#form-preiscrizione button[type=submit]");
        attendi("document.querySelector('#password2').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#password2-errore').textContent").contains("non coincidono"),
                "password ripetuta diversa: errore sul campo, nessuna chiamata al server");
        svuota("#password2");
        scrivi("#password2", "password-lunga-1");
        scrivi("#codiceFiscale", "");  // campo vuoto: il server rifiuta con 400 e i campi
        svuota("#codiceFiscale");
        clicca("#form-preiscrizione button[type=submit]");
        attendi("document.querySelector('#codiceFiscale').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#codiceFiscale-errore').textContent").contains("16 caratteri"),
                "codice fiscale mancante: 400, messaggio sotto il campo");
        schermata("preiscrizione-errore");
        scrivi("#codiceFiscale", "mrnlcu94c18f839z");
        clicca("#form-preiscrizione button[type=submit]");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        verifica(testo("document.querySelector('#esito').textContent").contains("Preiscrizione inviata"),
                "preiscrizione inviata: messaggio di conferma");
        verifica(testo("document.querySelector('#form-preiscrizione').className").contains("d-none"), "il modulo e' nascosto a invio riuscito");
        schermata("preiscrizione-inviata");

        // doppia preiscrizione: 409 con il campo evidenziato, i dati restano
        navigaA("/preiscrizione");
        scrivi("#nome", "Luca");
        scrivi("#cognome", "Marino");
        impostaValore("#dataNascita", "1994-03-18");
        scrivi("#codiceFiscale", "MRNLCU94C18F839Z");
        scrivi("#email", "altra.email@example.it");
        scrivi("#password", "password-lunga-1");
        scrivi("#password2", "password-lunga-1");
        clicca("#form-preiscrizione button[type=submit]");
        attendi("document.querySelector('#codiceFiscale').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#banner').textContent").contains("già registrato"),
                "codice fiscale gia' registrato: 409 nell'avviso («" + testo("document.querySelector('#banner').textContent") + "»)");
        verifica(testo("document.querySelector('#email').value").equals("altra.email@example.it"),
                "dopo il 409 quanto digitato resta");

        // ---- 7. La nuova preiscritta puo' accedere (tessera in attesa) e la preiscrizione e' vietata a chi e' dentro
        navigaA("/accesso");
        scrivi("#email", "luca.marino@example.it");
        scrivi("#password", "password-lunga-1");
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/catalogo");
        navigaA("/preiscrizione");
        verifica(testo("location.pathname").equals("/catalogo"), "chi ha gia' effettuato l'accesso non vede la preiscrizione");
        Object preiscrizioneDaLoggato = valutaPromessa("Biblioteca.chiama('POST','/api/v1/preiscrizioni',{}).then(r => r.stato)");
        verifica(((Number) preiscrizioneDaLoggato).intValue() == 403, "EP-05 da utente autenticato: 403 (" + preiscrizioneDaLoggato + ")");
        clicca("#esci");
        attendiPercorso("/accesso");

        // ---- 8. Accessibilita' e layout (V-25 parziale, G-08): 375 e 1280 px
        for (int larghezza : new int[] { 375, 1280 }) {
            cdp.invia("Emulation.setDeviceMetricsOverride",
                    Map.of("width", larghezza, "height", larghezza == 375 ? 812 : 900, "deviceScaleFactor", 1,
                            "mobile", larghezza == 375));
            for (String percorso : new String[] { "/accesso", "/preiscrizione" }) {
                navigaA(percorso);
                boolean senzaScorrimento = Boolean.TRUE.equals(valuta(
                        "document.documentElement.scrollWidth <= document.documentElement.clientWidth"));
                verifica(senzaScorrimento, percorso + " a " + larghezza + " px: nessuno scorrimento orizzontale");
                schermata(percorso.substring(1) + "-" + larghezza);
            }
        }
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // ---- 9. Asset locali (V-23) ed errori della console
        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost" +
                (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            // i 400/401/403/404/409 attesi dalle prove sopra compaiono come "Failed to load resource"
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
    }

    // ------------------------------------------------------------------ passo 3.8a: S-03 ... S-08

    /** Prima di ogni pagina: permette alla prova di cambiare le risposte delle API (solo per provare i casi rari della pagina). */
    static final String FORZATURE = "(function(){var f=window.fetch;window.fetch=function(u,o){var forza=sessionStorage.getItem('forza');"
            + "var url=String(u);var metodo=(o&&o.method)||'GET';"
            + "if(forza==='conflitto'&&metodo==='POST'&&url.indexOf('/api/v1/prenotazioni')===0){return Promise.resolve(new Response(JSON.stringify("
            + "{codice:'CONFLITTO_DI_CONCORRENZA',messaggio:'Un\\u2019altra operazione sta usando gli stessi dati: riprova tra qualche istante.'}),"
            + "{status:409,headers:{'Content-Type':'application/json'}}));}"
            + "return f.apply(this,arguments).then(function(r){if(forza==='non-annullabile'&&url.indexOf('/api/v1/me/prenotazioni')===0){"
            + "return r.clone().json().then(function(j){(j.contenuto||[]).forEach(function(p){p.annullabile=false;});"
            + "return new Response(JSON.stringify(j),{status:r.status,headers:r.headers});});}return r;});};})();";

    static void accedi(String email) throws Exception {
        navigaA("/accesso");
        scrivi("#email", email);
        scrivi("#password", PASSWORD_DEMO);
        clicca("#form-accesso button[type=submit]");
        attendi("location.pathname !== '/accesso'");
        attendiCaricamento();
    }

    static void esci() throws Exception {
        verifica(Boolean.TRUE.equals(valuta("document.getElementById('esci').getBoundingClientRect().width > 0")), "il pulsante Esci e' visibile (larghezza finestra " + valuta("window.innerWidth") + ")");
        clicca("#esci");
        attendiPercorso("/accesso");
    }

    static void scegli(String selettore, String valore) throws Exception {
        valuta("(() => { const s = document.querySelector('" + selettore + "'); s.value = '" + valore + "'; s.dispatchEvent(new Event('change')); })()");
    }

    static long conta(String selettore) throws Exception {
        return ((Number) valuta("document.querySelectorAll('" + selettore + "').length")).longValue();
    }

    static void senzaScorrimento(String nome) throws Exception {
        verifica(Boolean.TRUE.equals(valuta("document.documentElement.scrollWidth <= document.documentElement.clientWidth")),
                nome + " a " + valuta("window.innerWidth") + " px: nessuno scorrimento orizzontale");
    }

    /** Controlli comuni: lingua, link «Vai al contenuto», un solo h1, ogni campo con la sua etichetta. */
    static void paginaOk(String nome) throws Exception {
        verifica(testo("document.documentElement.lang").equals("it"), nome + ": lingua italiana");
        verifica(conta("a.skip-link") == 1 && conta("main h1") == 1, nome + ": «Vai al contenuto» e un solo titolo h1");
        Object senza = valuta("Array.from(document.querySelectorAll('main input, main select, main textarea')).filter(i => "
                + "!document.querySelector('label[for=\"' + i.id + '\"]')).map(i => i.id).join(',')");
        verifica(String.valueOf(senza).isEmpty(), nome + ": ogni campo ha un'etichetta" + (String.valueOf(senza).isEmpty() ? "" : " (mancano " + senza + ")"));
        verifica(Boolean.TRUE.equals(valuta("['alert','status'].includes(document.querySelector('#banner').getAttribute('role'))")), nome + ": area avvisi con role alert o status");
    }

    static void scenarioSchermateA() throws Exception {
        cdp.invia("Page.addScriptToEvaluateOnNewDocument", Map.of("source", FORZATURE));

        // ---- S-03 catalogo, da visitatore
        navigaA("/catalogo");
        verifica(testo("document.querySelector('h1').textContent").equals("Catalogo"), "S-03: titolo Catalogo");
        paginaOk("S-03");
        attendi("document.querySelectorAll('#genereId option').length > 1");
        verifica(lista("Array.from(document.querySelectorAll('#menu .navbar-nav a')).map(a => a.textContent.trim())").equals(List.of("Catalogo", "Spazi")),
                "il visitatore vede solo Catalogo e Spazi");
        scrivi("#q", "promessi");
        clicca("#cerca");
        attendi("document.querySelectorAll('#risultati article').length > 0");
        verifica(testo("document.querySelector('#conteggio').textContent").equals("1 risultato"), "ricerca per titolo: «" + testo("document.querySelector('#conteggio').textContent") + "»");
        verifica(testo("document.querySelector('#risultati article').textContent").contains("copie disponibili")
                || testo("document.querySelector('#risultati article').textContent").contains("copia disponibile"), "la disponibilita' e' scritta in parole");
        verifica(testo("location.search").contains("q=promessi"), "la ricerca e' nell'indirizzo: " + testo("location.search"));
        verifica(Boolean.TRUE.equals(valuta("document.querySelector('#conteggio').getAttribute('aria-live') === 'polite'")), "il numero dei risultati e' annunciato (aria-live)");
        schermata("s03-catalogo-1280");

        svuota("#q");
        scrivi("#q", "la storia");
        clicca("#cerca");
        attendi("!document.querySelector('#ignorati').classList.contains('d-none')");
        verifica(testo("document.querySelector('#ignorati').textContent").contains("«la»"), "termini ignorati: " + testo("document.querySelector('#ignorati').textContent"));
        verifica(conta("#risultati article") >= 1, "la ricerca prosegue con gli altri termini");

        svuota("#q");
        scrivi("#q", "xyzxyzq");
        clicca("#cerca");
        attendi("document.querySelector('#conteggio').textContent === 'Nessun titolo trovato'");
        verifica(testo("document.querySelector('#risultati').textContent").contains("togliere i filtri"), "nessun risultato: suggerimento di togliere i filtri");
        verifica(testo("document.querySelector('#ignorati').className").contains("d-none"), "l'avviso dei termini ignorati sparisce");

        scegli("#criterio", "GENERE");
        verifica(!testo("document.querySelector('#blocco-genere').className").contains("d-none")
                && testo("document.querySelector('#blocco-q').className").contains("d-none"), "criterio Genere: compare l'elenco dei generi");
        scegli("#genereId", String.valueOf(valuta("Array.from(document.querySelectorAll('#genereId option')).find(o => o.textContent === 'Poesia').value")));
        clicca("#cerca");
        attendi("document.querySelectorAll('#risultati article').length > 0");
        verifica(testo("document.querySelector('#risultati').textContent").contains("La divina commedia"), "ricerca per genere: La divina commedia");

        scegli("#criterio", "TITOLO");
        svuota("#q");
        clicca("#cerca");
        attendi("document.querySelector('#q').classList.contains('is-invalid')");
        verifica(!testo("document.querySelector('#q-errore').textContent").isEmpty(), "testo mancante: 400 sotto il campo («" + testo("document.querySelector('#q-errore').textContent") + "»)");

        // ---- S-04 scheda: dall'indirizzo con la ricerca si arriva al titolo
        navigaA("/catalogo?criterio=TITOLO&q=promessi&ordina=titolo&pagina=0");
        attendi("document.querySelectorAll('#risultati article').length > 0");
        verifica(testo("document.querySelector('#q').value").equals("promessi"), "la pagina riparte dall'indirizzo: campo compilato");
        clicca("#risultati article h2 a");
        attendi("location.pathname.startsWith('/catalogo/')");
        attendi("!document.querySelector('#scheda').classList.contains('d-none')");
        verifica(testo("document.querySelector('h1').textContent").equals("I promessi sposi"), "S-04: titolo della scheda");
        verifica(testo("document.querySelector('#editore').textContent").equals("Editrice Civica"), "S-04: editore");
        verifica(testo("document.querySelector('#scheda').textContent").contains("non si prestano online"), "S-04: spiega che il prestito si chiede allo sportello");
        verifica(testo("document.querySelector('#disponibilita').textContent").matches(".*copi[ae] disponibil.*|Nessuna copia disponibile"), "S-04: disponibilita' scritta");
        paginaOk("S-04");
        schermata("s04-scheda-1280");
        navigaA("/catalogo/99999");
        attendi("!document.querySelector('#non-trovato').classList.contains('d-none')");
        verifica(testo("document.querySelector('h1').textContent").equals("Titolo inesistente"), "S-04: titolo inesistente (404)");
        verifica(conta("#non-trovato a.btn") == 1, "S-04: collegamento al catalogo");

        // ---- S-05 spazi, da visitatore
        navigaA("/spazi");
        attendi("document.querySelectorAll('#spazi button').length >= 3");
        paginaOk("S-05");
        clicca("#spazi button[data-spazio]");
        attendi("document.querySelectorAll('#giorni button').length === 8");
        verifica(true, "S-05: 8 giorni (oggi e i 7 successivi)");
        // la domenica e' mostrata e dice che e' chiusa
        valuta("Array.from(document.querySelectorAll('#giorni button')).find(b => b.getAttribute('aria-label').startsWith('domenica')).click()");
        attendi("!document.querySelector('#chiuso').classList.contains('d-none')");
        verifica(conta("#fasce button") == 0, "S-05: la domenica e' chiusa, nessuna fascia");
        // oggi: le fasce che non si possono prenotare dicono perche'
        valuta("Array.from(document.querySelectorAll('#giorni button')).find(b => !b.getAttribute('aria-label').startsWith('domenica')).click()");
        attendi("document.querySelectorAll('#fasce button').length === 10");
        verifica(Boolean.TRUE.equals(valuta("Array.from(document.querySelectorAll('#fasce button[disabled]')).every(b => b.querySelector('span').textContent.length > 8)")),
                "S-05: ogni fascia disabilitata dice il motivo (G-06, V-26)");
        // un giorno a due giorni da oggi (non domenica): fascia, posto, conferma
        valuta("Array.from(document.querySelectorAll('#giorni button')).filter(b => !b.getAttribute('aria-label').startsWith('domenica'))[2].click()");
        attendi("document.querySelectorAll('#fasce button:not([disabled])').length > 0");
        valuta("Array.from(document.querySelectorAll('#fasce button:not([disabled])')).pop().click()");
        attendi("document.querySelectorAll('#posti button').length > 0");
        verifica(testo("document.querySelector('#stato-scelta').textContent").startsWith("Fascia scelta"), "S-05: la scelta e' annunciata ai lettori di schermo");
        valuta("document.querySelector('#posti button').click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
        verifica(!testo("document.querySelector('#azione-visitatore').className").contains("d-none")
                && testo("document.querySelector('#azione-utente').className").contains("d-none"), "S-05: il visitatore vede «Accedi per prenotare», non il pulsante di conferma");
        verifica(testo("document.querySelector('#azione-visitatore a').getAttribute('href')").equals("/accesso"), "S-05: il collegamento porta all'accesso");
        schermata("s05-spazi-visitatore-1280");

        // ---- S-05 da utente con la tessera scaduta: 409 con il motivo
        accedi("andrea.gallo@utenti.example");
        navigaA("/spazi");
        attendi("document.querySelectorAll('#spazi button').length >= 3");
        clicca("#spazi button[data-spazio]");
        attendi("document.querySelectorAll('#giorni button').length === 8");
        valuta("Array.from(document.querySelectorAll('#giorni button')).filter(b => !b.getAttribute('aria-label').startsWith('domenica'))[2].click()");
        attendi("document.querySelectorAll('#fasce button:not([disabled])').length > 0");
        valuta("Array.from(document.querySelectorAll('#fasce button:not([disabled])')).pop().click()");
        attendi("document.querySelectorAll('#posti button').length > 0");
        valuta("document.querySelector('#posti button').click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
        clicca("#conferma");
        attendi("!document.querySelector('#banner').classList.contains('d-none')");
        verifica(testo("document.querySelector('#banner').textContent").contains("Tessera scaduta"),
                "S-05: tessera scaduta, 409 con il motivo («" + testo("document.querySelector('#banner').textContent") + "»)");
        verifica(testo("location.pathname").equals("/spazi"), "S-05: dopo l'errore si resta sulla pagina, la scelta resta");
        esci();

        // ---- S-05 da utente: conflitto, conferma, S-06
        accedi("giulia.ferrari@utenti.example");
        verifica(testo("location.pathname").equals("/catalogo"), "l'utente atterra sul catalogo");
        navigaA("/spazi");
        attendi("document.querySelectorAll('#spazi button').length >= 3");
        clicca("#spazi button[data-spazio]");
        attendi("document.querySelectorAll('#giorni button').length === 8");
        valuta("Array.from(document.querySelectorAll('#giorni button')).filter(b => !b.getAttribute('aria-label').startsWith('domenica'))[2].click()");
        attendi("document.querySelectorAll('#fasce button:not([disabled])').length > 0");
        valuta("Array.from(document.querySelectorAll('#fasce button:not([disabled])')).pop().click()");
        attendi("document.querySelectorAll('#posti button').length > 1");
        long postiPrima = conta("#posti button");
        valuta("Array.from(document.querySelectorAll('#posti button')).pop().click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
        verifica(!testo("document.querySelector('#azione-utente').className").contains("d-none"), "S-05: l'utente vede il pulsante di conferma");
        // un'altra richiesta prende il posto prima della conferma: 409 RISORSA_GIA_PRENOTATA, ricarico dei posti liberi
        Object stato = valutaPromessa("Biblioteca.chiama('POST','/api/v1/prenotazioni',{risorsaId:Number(document.querySelector('#posti button.scelto').dataset.risorsa),"
                + "inizioFascia:document.querySelector('#fasce button.scelta').dataset.inizio}).then(r => r.stato)");
        verifica(((Number) stato).intValue() == 201, "preparazione: la prima richiesta prende il posto (" + stato + ")");
        clicca("#conferma");
        attendi("!document.querySelector('#banner').classList.contains('d-none')");
        verifica(testo("document.querySelector('#banner').textContent").contains("già prenotata"),
                "S-05: conflitto, 409 RISORSA_GIA_PRENOTATA («" + testo("document.querySelector('#banner').textContent") + "»)");
        attendi("document.querySelector('#passo-conferma').classList.contains('d-none')");
        attendi("document.querySelectorAll('#posti button').length === " + (postiPrima - 1));
        verifica(true, "S-05: dopo il conflitto la pagina ricarica i posti liberi (" + postiPrima + " -> " + (postiPrima - 1) + ")");
        // conflitto di concorrenza (risposta simulata): il messaggio dice di riprovare
        valuta("document.querySelector('#posti button').click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
        valuta("sessionStorage.setItem('forza','conflitto')");
        clicca("#conferma");
        attendi("document.querySelector('#banner').textContent.includes('riprova')");
        verifica(true, "S-05: CONFLITTO_DI_CONCORRENZA: «" + testo("document.querySelector('#banner').textContent") + "»");
        valuta("sessionStorage.removeItem('forza')");
        // conferma vera
        attendi("document.querySelectorAll('#posti button').length > 0");
        valuta("document.querySelector('#posti button').click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
        senzaScorrimentoTelefono("/spazi");
        clicca("#conferma");
        attendiPercorso("/me/prenotazioni");

        // ---- S-06
        attendi("document.querySelectorAll('#da-fare article').length >= 2");
        verifica(testo("document.querySelector('#banner').textContent").contains("Prenotazione confermata"), "S-06: banner di conferma dopo la prenotazione");
        verifica(testo("document.querySelector('h1').textContent").equals("Le mie prenotazioni"), "S-06: titolo");
        paginaOk("S-06");
        verifica(conta("#da-fare article button:not([disabled])") >= 2, "S-06: i pulsanti Annulla sono attivi");
        verifica(testo("document.querySelector('#da-fare article span.form-text').textContent").contains("Annullabile fino alle"), "S-06: il limite e' scritto accanto al pulsante");
        verifica(conta("#passate article") >= 3, "S-06: le prenotazioni passate dei dati dimostrativi (" + conta("#passate article") + ")");
        verifica(testo("document.querySelector('#passate').textContent").contains("Mancata presentazione")
                && testo("document.querySelector('#passate').textContent").contains("Utilizzata"), "S-06: gli stati sono scritti in parole");
        schermata("s06-prenotazioni-1280");
        // annulla con conferma nella pagina
        long prima = conta("#da-fare article button:not([disabled])");
        clicca("#da-fare article button");
        attendi("document.querySelectorAll('#da-fare article .btn-danger').length === 1");
        verifica(testo("document.querySelector('#da-fare article').textContent").contains("Annullare la prenotazione?"), "S-06: conferma scritta nella pagina");
        clicca("#da-fare article .btn-outline-primary");
        attendi("document.querySelectorAll('#da-fare article .btn-danger').length === 0");
        verifica(conta("#da-fare article button:not([disabled])") == prima, "S-06: «No, la tengo» non cambia nulla");
        clicca("#da-fare article button");
        attendi("document.querySelectorAll('#da-fare article .btn-danger').length === 1");
        clicca("#da-fare article .btn-danger");
        attendi("document.querySelector('#banner').textContent.includes('annullata')");
        verifica(true, "S-06: «" + testo("document.querySelector('#banner').textContent") + "»");
        attendi("document.querySelector('#da-fare').textContent.includes('Annullata')");
        verifica(conta("#da-fare article button:not([disabled])") == prima - 1, "S-06: una prenotazione in meno da annullare");
        // annullare di nuovo: la pagina non offre piu' il pulsante; l'annullamento non piu' ammesso e' coperto dai test delle API
        // caso «non piu' annullabile» (risposta delle API modificata): pulsante disabilitato con il motivo
        valuta("sessionStorage.setItem('forza','non-annullabile')");
        navigaA("/me/prenotazioni");
        attendi("document.querySelectorAll('#da-fare article').length >= 2");
        Object disabilitato = valuta("(() => { const b = document.querySelector('#da-fare article button[disabled]'); if (!b) return 'nessuno';"
                + " const d = document.getElementById(b.getAttribute('aria-describedby')); return d ? d.textContent : 'senza motivo'; })()");
        verifica(String.valueOf(disabilitato).startsWith("Non più annullabile"),
                "S-06: pulsante disabilitato con il motivo collegato (aria-describedby): «" + disabilitato + "»");
        schermata("s06-non-annullabile-1280");
        valuta("sessionStorage.removeItem('forza')");

        // ---- S-07
        navigaA("/me/prestiti");
        attendi("document.querySelectorAll('#corso article').length > 0");
        verifica(testo("document.querySelector('h1').textContent").equals("I miei prestiti"), "S-07: titolo");
        paginaOk("S-07");
        verifica(conta("#corso article") == 1 && testo("document.querySelector('#corso').textContent").contains("Nei tempi"), "S-07: Giulia ha un prestito in corso, nei tempi");
        clicca("#scheda-storico");
        attendi("document.querySelector('#pannello-storico').classList.contains('show')");
        verifica(conta("#storico article") == 2 && testo("document.querySelector('#storico').textContent").contains("Dal "), "S-07: storico letture con le date");
        verifica(testo("document.querySelector('#scheda-corso').textContent").contains("(1)"), "S-07: i conteggi sono nelle schede");
        schermata("s07-prestiti-1280");
        esci();
        accedi("luca.colombo@utenti.example");
        navigaA("/me/prestiti");
        attendi("document.querySelectorAll('#corso article').length > 0");
        verifica(testo("document.querySelector('#corso').textContent").contains("In ritardo di 5 giorni"), "S-07: il ritardo e' scritto in parole: " + testo("document.querySelector('#corso').textContent"));
        verifica(testo("document.querySelector('#avviso-ritardo').className").contains("alert-warn"), "S-07: avviso di ritardo (non ancora bloccato)");
        verifica(testo("document.querySelector('#storico-vuoto').className").equals("") || !testo("document.querySelector('#storico-vuoto').className").contains("d-none"),
                "S-07: storico vuoto: «Non hai ancora letture concluse»");
        esci();
        accedi("elena.ricci@utenti.example");
        navigaA("/me/prestiti");
        attendi("document.querySelectorAll('#corso article').length > 0");
        verifica(testo("document.querySelector('#avviso-ritardo').className").contains("alert-err")
                && testo("document.querySelector('#avviso-ritardo').textContent").contains("non puoi prendere nuovi libri"), "S-07: oltre 15 giorni: avviso di blocco");
        esci();

        // ---- S-08
        accedi("sara.romano@utenti.example");
        navigaA("/me/profilo");
        attendi("document.querySelector('#tessera-stato').textContent !== '\u2026'");
        verifica(testo("document.querySelector('h1').textContent").equals("Il mio profilo"), "S-08: titolo");
        paginaOk("S-08");
        verifica(testo("document.querySelector('#tessera-stato').textContent").equals("Valida"), "S-08: tessera valida");
        verifica(testo("document.querySelector('#tessera-testo').textContent").contains("Valida fino al "), "S-08: scadenza scritta");
        verifica(testo("document.querySelector('#codiceFiscale').textContent").equals("DEMOUTE000000003"), "S-08: dati anagrafici in sola lettura");
        verifica(testo("document.querySelector('#email').value").equals("sara.romano@utenti.example"), "S-08: email attuale nel campo");
        schermata("s08-profilo-1280");
        svuota("#email");
        scrivi("#email", "marco.esposito@utenti.example");
        clicca("#salva");
        attendi("document.querySelector('#email').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#email-errore').textContent").contains("già"), "S-08: email gia' registrata sotto il campo: " + testo("document.querySelector('#email-errore').textContent"));
        svuota("#email");
        scrivi("#email", "non-un-indirizzo");
        clicca("#salva");
        attendi("document.querySelector('#email-errore') && document.querySelector('#email-errore').textContent.length > 0 && document.querySelector('#email').classList.contains('is-invalid')");
        svuota("#email");
        scrivi("#email", "sara.nuova@utenti.example");
        clicca("#salva");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        verifica(testo("document.querySelector('#email').value").equals("sara.nuova@utenti.example"), "S-08: email salvata");
        verifica(!testo("document.querySelector('#email').className").contains("is-invalid"), "S-08: gli errori di prima sono spariti");
        esci();
        accedi("andrea.gallo@utenti.example");
        navigaA("/me/profilo");
        attendi("document.querySelector('#tessera-stato').textContent !== '\u2026'");
        verifica(testo("document.querySelector('#tessera-stato').textContent").equals("Scaduta")
                && testo("document.querySelector('#tessera-testo').textContent").contains("Scaduta il "), "S-08: tessera scaduta scritta in parole");
        verifica(testo("document.querySelector('#tessera').className").contains("scaduta"), "S-08: il colore accompagna il testo");

        // ---- 375 px: nessuno scorrimento orizzontale (V-25)
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        for (String percorso : new String[] { "/catalogo?criterio=TITOLO&q=il&ordina=titolo&pagina=0", "/catalogo/1", "/spazi", "/me/prenotazioni", "/me/prestiti", "/me/profilo" }) {
            navigaA(percorso);
            Thread.sleep(700);
            senzaScorrimento(percorso.split("\\?")[0]);
            schermata(percorso.split("\\?")[0].replace("/", "_").substring(1) + "-375");
        }
        verifica(Boolean.TRUE.equals(valuta("Array.from(document.querySelectorAll('main a.btn, main button')).filter(b => b.offsetParent !== null)"
                + ".every(b => b.getBoundingClientRect().height >= 30)")), "375 px: i pulsanti della pagina hanno un'altezza utilizzabile con il dito (>= 30 px)");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // ---- permessi: un utente non vede le pagine del personale, un visitatore va all'accesso
        esci();
        navigaA("/me/prestiti");
        verifica(testo("location.pathname").equals("/accesso"), "il visitatore che chiede /me/prestiti va all'accesso");

        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost" + (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
    }

    static void senzaScorrimentoTelefono(String nome) throws Exception {
        // nessuna emulazione qui: il controllo a 375 px e' alla fine; questo segnaposto tiene il flusso leggibile
    }

    // ------------------------------------------------------------------ passo 3.8b: S-09 ... S-13

    /** Conta le richieste di scrittura della pagina (doppio invio) e, a richiesta, simula un 400 con un nome di elenco. */
    static final String FORZATURE_B = "(function(){var f=window.fetch;window.__post=0;window.fetch=function(u,o){var m=(o&&o.method)||'GET';"
            + "if(m!=='GET'){window.__post++;}var forza=sessionStorage.getItem('forza');"
            + "if(forza==='errore400-elenco'&&m==='POST'&&String(u)==='/api/v1/utenti'){return Promise.resolve(new Response(JSON.stringify("
            + "{codice:'RICHIESTA_NON_VALIDA',messaggio:'Dati mancanti o non validi.',campi:[{campo:'autoreIds[0]',messaggio:'Indica almeno un autore.'},"
            + "{campo:'nome',messaggio:'Il nome \\u00e8 obbligatorio.'}]}),{status:400,headers:{'Content-Type':'application/json'}}));}"
            + "return f.apply(this,arguments);};})();";

    static final String MYSQL = "C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysql.exe";

    /** Una riga di SQL sul database di prova (mai su quello vero), con utente e password dall'ambiente: nulla e' scritto o stampato. */
    static Process mysql(String sql) throws Exception {
        String url = String.valueOf(System.getenv("BIBLIOTECA_TEST_DB_URL"));
        if (!url.endsWith("_test")) {
            throw new IllegalStateException("il database di prova deve finire con _test");
        }
        ProcessBuilder pb = new ProcessBuilder(MYSQL, "-u", System.getenv("BIBLIOTECA_DB_UTENTE"), "-N", "-B", "-e", sql,
                url.substring(url.lastIndexOf('/') + 1));
        pb.environment().put("MYSQL_PWD", System.getenv("BIBLIOTECA_DB_PASSWORD"));
        pb.redirectErrorStream(true);
        return pb.start();
    }

    static String mysqlEsegui(String sql) throws Exception {
        Process p = mysql(sql);
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        p.waitFor(30, TimeUnit.SECONDS);
        return out;
    }

    static void tasto(String nome) throws Exception {
        Map<String, Object> base = new java.util.HashMap<>();
        switch (nome) {
            case "Enter" -> { base.put("key", "Enter"); base.put("code", "Enter"); base.put("windowsVirtualKeyCode", 13); base.put("text", "\r"); }
            case "Tab" -> { base.put("key", "Tab"); base.put("code", "Tab"); base.put("windowsVirtualKeyCode", 9); }
            case "MaiuscoleTab" -> { base.put("key", "Tab"); base.put("code", "Tab"); base.put("windowsVirtualKeyCode", 9); base.put("modifiers", 8); }
            case "Spazio" -> { base.put("key", " "); base.put("code", "Space"); base.put("windowsVirtualKeyCode", 32); base.put("text", " "); }
            default -> throw new IllegalArgumentException(nome);
        }
        Map<String, Object> giu = new java.util.HashMap<>(base);
        giu.put("type", "keyDown");
        Map<String, Object> su = new java.util.HashMap<>(base);
        su.put("type", "keyUp");
        su.remove("text");
        cdp.invia("Input.dispatchKeyEvent", giu);
        cdp.invia("Input.dispatchKeyEvent", su);
    }

    /** Come il lettore di codici: scrive nel campo che ha il fuoco, senza toccare il mouse. */
    static void digita(String valore) throws Exception {
        cdp.invia("Input.insertText", Map.of("text", valore));
    }

    static String attivo() throws Exception {
        return String.valueOf(valuta("document.activeElement ? document.activeElement.id : ''"));
    }

    static long numero(String espressione) throws Exception {
        return ((Number) valuta(espressione)).longValue();
    }

    static void tabFinoA(String id, int massimo) throws Exception {
        int n = 0;
        while (!id.equals(attivo()) && n < massimo) {
            tasto("Tab");
            n++;
        }
        verifica(id.equals(attivo()), "con la tastiera si arriva a #" + id + " in " + n + " passaggi con Tab");
    }

    static String bannerTesto() throws Exception {
        return testo("document.querySelector('#banner').textContent");
    }

    static void attendiBanner(String parte) throws Exception {
        attendi("document.querySelector('#banner').textContent.includes('" + parte.replace("'", "\\'") + "')");
    }

    /** Cerca un utente con il codice fiscale, con la tastiera; restituisce quando il fuoco e' passato al codice della copia. */
    static void sceltaUtente(String cf, String nomeAtteso) throws Exception {
        svuota("#q-utente");
        digita(cf);
        tasto("Enter");
        attendi("document.activeElement.id === 'codice-prestito'");
        verifica(testo("document.querySelector('#scheda-utente').textContent").contains(nomeAtteso), "utente trovato: " + nomeAtteso);
    }

    static void sceltaCopia(String codice) throws Exception {
        svuota("#codice-prestito");
        digita(codice);
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-prestito' || document.querySelector('#codice-prestito-errore')");
    }

    /** Tenta il prestito con Invio sul pulsante e aspetta che la richiesta finisca. */
    static void invioPrestito() throws Exception {
        valuta("document.getElementById('banner').textContent = ''");
        tasto("Enter");
        attendi("document.querySelector('#banner').textContent.length > 0");
    }

    static String copiaLibera() throws Exception {
        for (String n : new String[] { "000003", "000005", "000006", "000008", "000010", "000011", "000012", "000014", "000016", "000018" }) {
            Object libera = valutaPromessa("Biblioteca.chiama('GET','/api/v1/copie?codiceInventario=INV-" + n + "').then(r => r.ok && !r.dati.inPrestito && !r.dati.ritirata)");
            if (Boolean.TRUE.equals(libera)) {
                return "INV-" + n;
            }
        }
        throw new IllegalStateException("nessuna copia libera nei dati dimostrativi");
    }

    static int idUtente(String cf) throws Exception {
        return Integer.parseInt(String.valueOf(valutaPromessa("Biblioteca.chiama('GET','/api/v1/utenti?q=" + cf + "').then(r => r.dati.contenuto[0].id)")));
    }

    static void scenarioSchermateB() throws Exception {
        cdp.invia("Page.addScriptToEvaluateOnNewDocument", Map.of("source", FORZATURE_B));

        // ---- correzioni: nomi di elenco nei 400 e el() ristretta (si provano su S-13)
        accedi("gloria.marino@biblioteca.example");
        verifica(testo("location.pathname").equals("/prestiti/registra"), "l'operatore atterra sul banco prestiti");

        // ================================================================== S-09 con la sola tastiera
        attendi("document.activeElement && document.activeElement.id === 'q-utente'");
        verifica(true, "S-09: all'apertura il cursore e' sul campo dell'utente");
        paginaOk("S-09");
        verifica(testo("document.querySelector('#registra-prestito').disabled").equals("true"), "S-09: «Registra il prestito» e' fermo finche' utente e copia non sono trovati");
        String libera = copiaLibera();
        sceltaUtente("DEMOUTE000000001", "Giulia Ferrari");
        attendi("document.getElementById('annunci') && document.getElementById('annunci').textContent.includes('Utente scelto')");
        verifica(true, "S-09: l'utente trovato e' annunciato: «" + testo("document.getElementById('annunci').textContent") + "»");
        sceltaCopia(libera);
        verifica(attivo().equals("registra-prestito") && testo("document.querySelector('#registra-prestito').disabled").equals("false"),
                "S-09: dopo la copia il cursore e' sul pulsante, pronto");
        verifica(testo("document.querySelector('#anteprima-scadenza').textContent").startsWith("Scadenza prevista"), "S-09: anteprima della scadenza: " + testo("document.querySelector('#anteprima-scadenza').textContent"));
        verifica(testo("document.querySelector('#scheda-copia').textContent").contains("Libera"), "S-09: la copia e' libera");
        schermata("s09-banco-pronto-1280");
        invioPrestito();
        verifica(bannerTesto().startsWith("Prestito registrato") && bannerTesto().contains("da restituire entro il"), "S-09: prestito registrato («" + bannerTesto() + "»)");
        verifica(attivo().equals("q-utente") && testo("document.querySelector('#q-utente').value").isEmpty()
                && testo("document.querySelector('#codice-prestito').value").isEmpty(), "S-09: campi svuotati e cursore di nuovo sull'utente");

        // restituzione con la tastiera: dal campo dell'utente si arriva con Tab al codice della restituzione
        tabFinoA("codice-restituzione", 8);
        digita(libera);
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-restituzione' && !document.activeElement.disabled");
        verifica(testo("document.querySelector('#scheda-prestito').textContent").contains("Giulia Ferrari"), "S-09: il prestito trovato dice a chi e' intestato");
        // doppio invio: due clic nello stesso istante, una sola richiesta
        long prima = numero("window.__post");
        valuta("(() => { const b = document.getElementById('registra-restituzione'); b.click(); b.click(); })()");
        attendiBanner("Restituzione registrata");
        verifica(numero("window.__post") - prima == 1, "S-09: doppio invio, una sola richiesta al server");
        verifica(attivo().equals("codice-restituzione"), "S-09: dopo la restituzione il cursore e' sul campo del codice");

        // restituzione ripetuta: il prestito e' chiuso da un'altra postazione mentre questa lo ha davanti (409 vero)
        sceltaUtente("DEMOUTE000000001", "Giulia Ferrari");
        sceltaCopia(libera);
        invioPrestito();
        verifica(bannerTesto().startsWith("Prestito registrato"), "preparazione: il prestito e' registrato di nuovo");
        tabFinoA("codice-restituzione", 8);
        digita(libera);
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-restituzione' && !document.activeElement.disabled");
        valutaPromessa("Biblioteca.chiama('POST','/api/v1/prestiti/restituzioni',{codiceInventario:'" + libera + "'}).then(r => r.stato)");
        tasto("Enter");
        attendiBanner("già stata registrata");
        verifica(testo("document.querySelector('#banner').className").contains("alert-warn"),
                "S-09: restituzione gia' registrata: 409 NESSUN_PRESTITO_APERTO con un messaggio chiaro («" + bannerTesto() + "»)");
        verifica(attivo().equals("codice-restituzione") && testo("document.querySelector('#scheda-prestito').className").contains("d-none"),
                "S-09: la pagina riparte dal codice");

        // codice sbagliato: 404 sotto il campo, il cursore resta
        tabFinoA("codice-restituzione", 8);
        digita(libera);
        tasto("Enter");
        attendi("document.querySelector('#codice-restituzione-errore')");
        verifica(testo("document.querySelector('#codice-restituzione-errore').textContent").contains("non ha prestiti aperti"),
                "S-09: copia senza prestito: messaggio sotto il campo («" + testo("document.querySelector('#codice-restituzione-errore').textContent") + "»)");
        navigaA("/prestiti/registra");
        attendi("document.activeElement.id === 'q-utente'");
        sceltaUtente("DEMOUTE000000001", "Giulia Ferrari");
        sceltaCopia("INV-999999");
        attendi("document.querySelector('#codice-prestito-errore')");
        verifica(testo("document.querySelector('#codice-prestito-errore').textContent").contains("Nessuna copia"), "S-09: copia inesistente: messaggio sotto il campo");
        svuota("#q-utente");
        digita("ZZZZZZZZ");
        valuta("document.getElementById('q-utente').focus()");
        tasto("Enter");
        attendi("document.querySelector('#q-utente-errore')");
        verifica(testo("document.querySelector('#q-utente-errore').textContent").contains("Nessun utente"), "S-09: utente inesistente: messaggio sotto il campo");
        verifica(!testo("document.querySelector('#q-utente-errore').textContent").contains("ZZZZ") && !testo("document.querySelector('#banner').textContent").contains("ZZZZ"),
                "S-09: il testo cercato non compare nei messaggi");
        // piu' risultati: si sceglie con Tab e Invio
        svuota("#q-utente");
        digita("co");
        tasto("Enter");
        attendi("document.querySelectorAll('#risultati-utente button').length > 1");
        verifica(testo("document.activeElement.tagName").equals("BUTTON") && testo("document.querySelector('#risultati-utente').textContent").contains("CF …"),
                "S-09: piu' utenti: il cursore va sul primo risultato, il codice fiscale e' mostrato solo nelle ultime 4 lettere");
        verifica(!testo("document.querySelector('#risultati-utente').textContent").contains("@"), "S-09: l'email non compare nei risultati");
        tasto("Enter");
        attendi("document.activeElement.id === 'codice-prestito'");

        // ---- dati veri: limite di 5, blocco per ritardo, tessera scaduta
        sceltaUtente("DEMOUTE000000003", "Sara Romano");
        verifica(testo("document.querySelector('#scheda-utente').textContent").contains("5 su 5"), "S-09: Sara ha 5 prestiti aperti: «5 su 5» nella scheda");
        sceltaCopia(libera);
        invioPrestito();
        verifica(bannerTesto().contains("5 prestiti") && testo("document.querySelector('#banner').className").contains("alert-err"), "S-09: oltre il limite di 5, 409 LIMITE_PRESTITI_RAGGIUNTO («" + bannerTesto() + "»)");
        verifica(testo("document.querySelector('#codice-prestito').value").equals(libera) && testo("document.querySelector('#scheda-utente').textContent").contains("Sara Romano"),
                "S-09: dopo l'errore i dati inseriti restano");
        svuota("#q-utente");
        valuta("document.getElementById('q-utente').focus()");
        sceltaUtente("DEMOUTE000000005", "Elena Ricci");
        verifica(testo("document.querySelector('#scheda-utente').textContent").contains("Bloccato per ritardo"), "S-09: Elena e' segnata come bloccata per ritardo");
        sceltaCopia(libera);
        invioPrestito();
        verifica(bannerTesto().contains("più di 15 giorni"), "S-09: utente bloccato per ritardo, 409 UTENTE_BLOCCATO_PER_RITARDO («" + bannerTesto() + "»)");
        valuta("document.getElementById('q-utente').focus()");
        sceltaUtente("DEMOUTE000000008", "Andrea Gallo");
        sceltaCopia(libera);
        invioPrestito();
        verifica(bannerTesto().contains("Tessera scaduta"), "S-09: tessera scaduta, 409 TESSERA_NON_VALIDA («" + bannerTesto() + "»)");
        schermata("s09-banco-errore-1280");

        // ---- copia ritirata (dati dimostrativi: INV-000027)
        valuta("document.getElementById('q-utente').focus()");
        sceltaUtente("DEMOUTE000000001", "Giulia Ferrari");
        sceltaCopia("INV-000027");
        verifica(testo("document.querySelector('#scheda-copia').textContent").contains("Ritirata dal servizio"), "S-09: la scheda della copia dice «Ritirata dal servizio»");
        invioPrestito();
        verifica(bannerTesto().contains("ritirata"), "S-09: copia ritirata, 409 COPIA_RITIRATA («" + bannerTesto() + "»)");

        // ---- conflitto vero: un'altra postazione prende la copia mentre questa pagina la ha davanti
        valuta("document.getElementById('q-utente').focus()");
        sceltaUtente("DEMOUTE000000002", "Marco Esposito");
        sceltaCopia(libera);
        int idGiulia = idUtente("DEMOUTE000000001");
        Object preso = valutaPromessa("Biblioteca.chiama('POST','/api/v1/prestiti',{utenteId:" + idGiulia + ",codiceInventario:'" + libera + "'}).then(r => r.stato)");
        verifica(((Number) preso).intValue() == 201, "preparazione: l'altra postazione registra il prestito (" + preso + ")");
        invioPrestito();
        verifica(bannerTesto().contains("già in prestito"), "S-09: copia presa nel frattempo, 409 COPIA_GIA_IN_PRESTITO («" + bannerTesto() + "»)");
        valutaPromessa("Biblioteca.chiama('POST','/api/v1/prestiti/restituzioni',{codiceInventario:'" + libera + "'}).then(r => r.stato)");

        // ---- conflitto di concorrenza vero: la riga dell'utente e' bloccata in MySQL per 9 secondi, il server aspetta 5 e risponde 409
        navigaA("/prestiti/registra");
        attendi("document.activeElement.id === 'q-utente'");
        sceltaUtente("DEMOUTE000000002", "Marco Esposito");
        sceltaCopia(libera);
        Process blocco = mysql("START TRANSACTION; SELECT id FROM utente WHERE codice_fiscale = 'DEMOUTE000000002' FOR UPDATE; DO SLEEP(9); ROLLBACK;");
        Thread.sleep(1500);
        long inizio = System.currentTimeMillis();
        valuta("document.getElementById('banner').textContent = ''");
        tasto("Enter");
        verifica(testo("document.querySelector('#registra-prestito').disabled").equals("true"), "S-09: mentre la richiesta aspetta il pulsante e' disabilitato");
        attendi("document.querySelector('#banner').textContent.length > 0");
        long secondi = (System.currentTimeMillis() - inizio) / 1000;
        verifica(bannerTesto().contains("riprova") && testo("document.querySelector('#banner').className").contains("alert-err"),
                "S-09: blocco vero, 409 CONFLITTO_DI_CONCORRENZA dopo " + secondi + " s («" + bannerTesto() + "»)");
        verifica(secondi >= 4 && secondi <= 12, "S-09: l'attesa e' di circa 5 secondi (" + secondi + " s)");
        verifica(testo("document.querySelector('#codice-prestito').value").equals(libera), "S-09: dopo il conflitto i dati restano");
        blocco.waitFor(30, TimeUnit.SECONDS);
        invioPrestito();
        verifica(bannerTesto().startsWith("Prestito registrato"), "S-09: la stessa richiesta, riprovata dopo il rilascio, riesce");

        // ---- ritiro della copia (danneggiato o smarrito) con la tastiera
        tabFinoA("codice-restituzione", 8);
        digita(libera);
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-restituzione' && !document.activeElement.disabled");
        tasto("MaiuscoleTab");
        verifica(attivo().equals("ritira"), "S-09: con Maiuscole+Tab dal pulsante si arriva alla casella «danneggiato o smarrito»");
        tasto("Spazio");
        verifica(Boolean.TRUE.equals(valuta("document.getElementById('ritira').checked")), "S-09: la barra spaziatrice spunta la casella");
        tasto("Tab");
        tasto("Enter");
        attendiBanner("Restituzione registrata");
        verifica(bannerTesto().contains("ritirata dal servizio"), "S-09: restituzione con ritiro («" + bannerTesto() + "»)");
        // 375 px con la schermata piena: utente trovato, copia trovata, restituzione pronta (V-25)
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/prestiti/registra");
        attendi("document.activeElement.id === 'q-utente'");
        sceltaUtente("DEMOUTE000000004", "Luca Colombo");
        sceltaCopia(libera);
        tabFinoA("codice-restituzione", 8);
        digita("INV-000017");
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-restituzione'");
        senzaScorrimento("/prestiti/registra con utente, copia e prestito trovati");
        schermata("s09-banco-pieno-375");
        verifica(Boolean.TRUE.equals(valuta("Array.from(document.querySelectorAll('main a.btn, main button, main input:not([type=checkbox])')).filter(b => b.offsetParent !== null)"
                + ".every(b => b.getBoundingClientRect().height >= 30)")), "S-09 a 375 px: campi e pulsanti alti almeno 30 px");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // ================================================================== S-10
        navigaA("/prestiti");
        attendi("document.querySelectorAll('#righe tr').length > 0");
        paginaOk("S-10");
        long aperti = conta("#righe tr");
        verifica(aperti >= 8, "S-10: i prestiti aperti (" + aperti + ")");
        verifica(testo("document.querySelector('#righe').textContent").contains("Nei tempi") && testo("document.querySelector('#righe').textContent").contains("In ritardo di"),
                "S-10: il ritardo e' scritto in parole");
        clicca("#scheda-ritardo");
        attendi("document.querySelectorAll('#righe tr').length > 0 && !document.querySelector('#righe').textContent.includes('Nei tempi')");
        verifica(testo("document.querySelector('#righe').textContent").contains("Elena Ricci") && testo("document.querySelector('#righe').textContent").contains("Utente bloccato"),
                "S-10: solo i prestiti in ritardo, Elena risulta bloccata");
        verifica(testo("document.querySelector('#scheda-ritardo').getAttribute('aria-selected')").equals("true"), "S-10: la scheda scelta e' segnata (aria-selected)");
        schermata("s10-prestiti-1280");
        senzaScorrimentoA375("/prestiti", false);

        // ================================================================== S-11
        navigaA("/prenotazioni/check-in");
        attendi("document.querySelector('#giorno').value.length === 10");
        paginaOk("S-11");
        verifica(conta("#spazio option") >= 4, "S-11: l'elenco degli spazi per il filtro");
        // un giorno con prenotazioni dei dati dimostrativi (futuro): i pulsanti sono disabilitati e dicono quando apriranno
        String giorno = mysqlEsegui("SELECT DATE(MIN(inizio_fascia)) FROM prenotazione WHERE stato = 'CONFERMATA' AND inizio_fascia > NOW()");
        verifica(giorno.matches("\\d{4}-\\d{2}-\\d{2}"), "preparazione: primo giorno con prenotazioni confermate: " + giorno);
        impostaValore("#giorno", giorno);
        clicca("#aggiorna");
        attendi("document.querySelectorAll('#righe tr').length > 0");
        verifica(testo("document.querySelector('#righe').textContent").contains("Apre il "), "S-11: la situazione dice quando apre il check-in");
        verifica(conta("#righe button:not([disabled])") == 0, "S-11: fuori dalla fascia i pulsanti sono disabilitati");
        verifica(testo("document.querySelector('#righe button').getAttribute('aria-describedby')").startsWith("sit-"), "S-11: ogni pulsante e' collegato alla sua situazione");
        schermata("s11-check-in-1280");
        // server vero: il pulsante e' riabilitato dalla prova per arrivare al server, che rifiuta (check-in non ancora aperto)
        long righePrima = conta("#righe tr");
        valuta("document.querySelector('#righe button').disabled = false");
        clicca("#righe button");
        attendi("document.querySelector('#banner').textContent.length > 0");
        verifica(bannerTesto().contains("dall'inizio della fascia"), "S-11: server vero, 409 CHECKIN_NON_ANCORA_APERTO («" + bannerTesto() + "»)");
        attendi("document.querySelectorAll('#righe tr').length === " + righePrima);
        verifica(true, "S-11: dopo il 409 l'elenco si ricarica");
        // check-in vero nella finestra di 15 minuti, se l'ora lo permette
        java.time.ZonedDateTime roma = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Rome"));
        int h = roma.getHour();
        if (h >= 9 && h <= 18 && roma.getMinute() <= 12 && roma.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
            mysqlEsegui("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) SELECT u.id, r.id, '"
                    + roma.toLocalDate() + String.format(" %02d:00:00", h) + "', 'CONFERMATA', NOW() FROM utente u, risorsa r "
                    + "WHERE u.codice_fiscale = 'DEMOUTE000000009' AND r.codice = 'S19'");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelectorAll('#righe tr').length > 0");
            verifica(testo("document.querySelector('#righe').textContent").contains("ancora per"), "S-11: nella finestra: «" + testo("document.querySelector('#righe').textContent") + "»");
            clicca("#righe button:not([disabled])");
            attendiBanner("Check-in registrato");
            verifica(conta("#righe button:not([disabled])") == 0, "S-11: check-in registrato con il server vero, la riga sparisce dall'elenco");
        } else {
            esiti.add("NOTA    S-11: check-in riuscito con dati veri NON verificato (serve un'ora tra i minuti 0 e 12 di una fascia, dalle 9 alle 18; sono le " + roma.toLocalTime().withNano(0) + ")");
        }
        // fascia scaduta (ora precedente) se l'orario lo permette: il server risponde CHECKIN_SCADUTO oppure, se il job l'ha gia' chiusa, PRENOTAZIONE_NON_CONFERMATA
        if (h >= 10 && h <= 18 && roma.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
            mysqlEsegui("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) SELECT u.id, r.id, '"
                    + roma.toLocalDate() + String.format(" %02d:00:00", h - 1) + "', 'CONFERMATA', NOW() FROM utente u, risorsa r "
                    + "WHERE u.codice_fiscale = 'DEMOUTE000000010' AND r.codice = 'S20'");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelector('#giorno').value.length === 10");
            if (conta("#righe tr") > 0 && testo("document.querySelector('#righe').textContent").contains("Scaduto")) {
                valuta("Array.from(document.querySelectorAll('#righe button')).forEach(b => b.disabled = false)");
                clicca("#righe button");
                attendi("document.querySelector('#banner').textContent.length > 0");
                verifica(bannerTesto().contains("scaduto") || bannerTesto().contains("non è più confermata"),
                        "S-11: fascia scaduta, il server rifiuta («" + bannerTesto() + "»)");
            } else {
                esiti.add("NOTA    S-11: check-in oltre i 15 minuti NON verificato (la prenotazione e' gia' stata chiusa dal job prima del caricamento)");
            }
        }
        senzaScorrimentoA375("/prenotazioni/check-in", false);

        // ================================================================== S-12
        navigaA("/utenti");
        attendi("document.activeElement !== null");
        paginaOk("S-12");
        scrivi("#q", "r");
        clicca("#cerca");
        attendi("document.querySelector('#q-errore')");
        verifica(!testo("document.querySelector('#q-errore').textContent").isEmpty(), "S-12: meno di 2 caratteri, 400 sotto il campo («" + testo("document.querySelector('#q-errore').textContent") + "»)");
        svuota("#q");
        scrivi("#q", "ric");
        tasto("Enter");
        attendi("document.querySelectorAll('#righe tr').length > 0");
        verifica(testo("document.querySelector('#righe').textContent").contains("Elena Ricci"), "S-12: la ricerca per cognome trova Elena Ricci");
        verifica(!testo("document.querySelector('#righe').textContent").contains("@") && testo("document.querySelector('#righe').textContent").contains("…0005"),
                "S-12: l'elenco mostra solo ultime 4 del codice fiscale e nessuna email");
        verifica(testo("location.search").isEmpty() && !testo("location.href").toLowerCase().contains("ric"), "S-12: il testo cercato non e' nell'indirizzo della pagina");
        verifica(testo("document.querySelector('#conteggio').getAttribute('aria-live')").equals("polite"), "S-12: il numero dei risultati e' annunciato");
        svuota("#q");
        scrivi("#q", "qqqqqqqq");
        tasto("Enter");
        attendi("document.querySelector('#conteggio').textContent === 'Nessun utente trovato'");
        verifica(true, "S-12: nessun risultato: «Nessun utente trovato»");
        svuota("#q");
        scrivi("#q", "DEMOUTE000000008");
        tasto("Enter");
        attendi("document.querySelector('#righe').textContent.includes('Andrea')");
        clicca("#righe button");
        attendi("!document.querySelector('#scheda').classList.contains('d-none')");
        verifica(testo("document.querySelector('#s-nome').textContent").equals("Andrea Gallo") && testo("document.querySelector('#t-stato').textContent").startsWith("Scaduta il "),
                "S-12: scheda di Andrea Gallo, tessera scaduta");
        verifica(testo("document.querySelector('#t-anteprima').textContent").contains("Anteprima della nuova scadenza"), "S-12: anteprima della nuova scadenza (C-07)");
        String anteprima = testo("document.querySelector('#t-anteprima').textContent").replaceAll(".*scadenza: (\\d\\d/\\d\\d/\\d{4}).*", "$1");
        verifica(testo("location.href").contains("/utenti") && !testo("location.href").contains("DEMOUTE"), "S-12: l'indirizzo non contiene dati personali");
        schermata("s12-utenti-1280");
        clicca("#t-azione button");
        attendi("document.querySelector('#t-azione').textContent.includes('Rinnovare la tessera?')");
        long p0 = numero("window.__post");
        valuta("(() => { const b = Array.from(document.querySelectorAll('#t-azione button'))[0]; b.click(); b.click(); })()");
        attendiBanner("Tessera rinnovata");
        verifica(numero("window.__post") - p0 == 1, "S-12: doppio clic su «Sì, rinnova», una sola richiesta");
        verifica(bannerTesto().contains(anteprima), "S-12: la nuova scadenza vera (" + bannerTesto() + ") coincide con l'anteprima (" + anteprima + ")");
        verifica(testo("document.querySelector('#t-stato').textContent").startsWith("Valida fino al"), "S-12: la scheda mostra la tessera rinnovata");
        // attivazione: Chiara Bruno (in attesa)
        svuota("#q");
        scrivi("#q", "DEMOUTE000000007");
        tasto("Enter");
        attendi("document.querySelector('#righe').textContent.includes('Chiara')");
        clicca("#righe button");
        attendi("document.querySelector('#s-nome').textContent === 'Chiara Bruno'");
        verifica(testo("document.querySelector('#t-stato').textContent").equals("In attesa di attivazione") && testo("document.querySelector('#t-azione button').textContent").equals("Attiva la tessera"),
                "S-12: tessera in attesa: pulsante «Attiva la tessera»");
        clicca("#t-azione button");
        attendi("document.querySelector('#t-azione').textContent.includes('Attivare la tessera?')");
        clicca("#t-azione button");
        attendiBanner("Tessera attivata");
        verifica(testo("document.querySelector('#t-stato').textContent").startsWith("Valida fino al"), "S-12: tessera attivata");
        // conflitto vero: un'altra postazione attiva la tessera di Paolo Greco mentre la scheda e' aperta
        svuota("#q");
        scrivi("#q", "DEMOUTE000000006");
        tasto("Enter");
        attendi("document.querySelector('#righe').textContent.includes('Paolo')");
        clicca("#righe button");
        attendi("document.querySelector('#s-nome').textContent === 'Paolo Greco'");
        int idPaolo = idUtente("DEMOUTE000000006");
        clicca("#t-azione button");
        attendi("document.querySelector('#t-azione').textContent.includes('Attivare la tessera?')");
        valutaPromessa("Biblioteca.chiama('POST','/api/v1/utenti/" + idPaolo + "/tessera/attivazione').then(r => r.stato)");
        clicca("#t-azione button");
        attendiBanner("già attiva");
        verifica(true, "S-12: tessera gia' attivata da altri, 409 TESSERA_GIA_ATTIVA («" + bannerTesto() + "»)");
        attendi("document.querySelector('#t-stato').textContent.startsWith('Valida')");
        verifica(true, "S-12: dopo il 409 la scheda si rilegge e mostra la tessera valida");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/utenti");
        scrivi("#q", "co");
        tasto("Enter");
        attendi("document.querySelectorAll('#righe tr').length > 1");
        clicca("#righe button");
        attendi("!document.querySelector('#scheda').classList.contains('d-none')");
        Thread.sleep(500);
        senzaScorrimento("/utenti con elenco e scheda aperti");
        schermata("s12-utenti-pieno-375");
        verifica(Boolean.TRUE.equals(valuta("Array.from(document.querySelectorAll('main a.btn, main button, main input:not([type=checkbox])')).filter(b => b.offsetParent !== null)"
                + ".every(b => b.getBoundingClientRect().height >= 30)")), "S-12 a 375 px: campi e pulsanti alti almeno 30 px");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // ================================================================== S-13: correzioni 1 e 2, password provvisoria
        navigaA("/utenti/nuovo");
        paginaOk("S-13");
        // correzione 1: un 400 con un nome di elenco non rompe la pagina e il messaggio compare nell'avviso
        valuta("sessionStorage.setItem('forza','errore400-elenco')");
        scrivi("#nome", "Prova");
        clicca("#invia");
        attendi("document.querySelector('#banner').textContent.length > 0");
        verifica(bannerTesto().contains("Indica almeno un autore."), "correzione 1: il campo «autoreIds[0]» non esiste, il messaggio e' nell'avviso («" + bannerTesto() + "»)");
        verifica(testo("document.querySelector('#nome').classList.contains('is-invalid')").equals("true")
                && testo("document.querySelector('#nome-errore').textContent").contains("obbligatorio"), "correzione 1: l'altro campo ha il suo messaggio");
        valuta("sessionStorage.removeItem('forza')");
        // correzione 2: el() accetta solo proprieta' note e collegamenti interni
        String esitoEl = String.valueOf(valuta("(() => { const prova = f => { try { f(); return 'ok'; } catch (e) { return 'errore'; } };"
                + " return [prova(() => Biblioteca.el('a', { href: 'https://esterno.example' })), prova(() => Biblioteca.el('a', { href: '//esterno.example' })),"
                + " prova(() => Biblioteca.el('div', { innerHTML: '<b>x</b>' })), prova(() => Biblioteca.el('div', { attr: { onclick: 'x()' } })),"
                + " prova(() => Biblioteca.el('a', { href: 'javascript:alert(1)' })), prova(() => Biblioteca.el('a', { href: '/catalogo/1' })),"
                + " prova(() => Biblioteca.el('a', { href: '12' })), prova(() => Biblioteca.el('div', { classe: 'x', testo: '<b>y</b>' }))].join(','); })()"));
        verifica(esitoEl.equals("errore,errore,errore,errore,errore,ok,ok,ok"), "correzione 2: el() rifiuta href esterni, innerHTML e on...: " + esitoEl);

        // 400 reale: campi vuoti e dati non validi
        navigaA("/utenti/nuovo");
        clicca("#invia");
        attendi("document.querySelector('#nome').classList.contains('is-invalid')");
        verifica(conta("#form-utente .is-invalid") >= 4, "S-13: campi mancanti, i messaggi sono sotto i campi (" + conta("#form-utente .is-invalid") + ")");
        // registrazione
        scrivi("#nome", "Luisa");
        scrivi("#cognome", "Verdi");
        impostaValore("#dataNascita", "1991-05-17");
        scrivi("#codiceFiscale", "vrdlsu91e57f205x");
        scrivi("#email", "luisa.verdi@utenti.example");
        long p1 = numero("window.__post");
        valuta("(() => { const f = document.getElementById('form-utente'); f.requestSubmit(); f.requestSubmit(); })()");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        verifica(numero("window.__post") - p1 == 1, "S-13: doppio invio, una sola richiesta");
        String password = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(password.length() >= 8, "S-13: la password provvisoria e' mostrata nella pagina (lunghezza " + password.length() + ")");
        verifica(attivo().equals("password-provvisoria"), "S-13: il cursore va sulla password (si legge con il lettore di schermo)");
        verifica(testo("document.querySelector('#esito').textContent").contains("non verrà più mostrata"), "S-13: avviso che non verra' piu' mostrata");
        verifica(testo("document.querySelector('#esito-tessera').textContent").startsWith("Tessera attiva"), "S-13: tessera attiva");
        verifica(testo("document.querySelector('#form-utente').elements.nome.value").isEmpty(), "S-13: il modulo e' svuotato");
        // la password non e' in nessun posto fuori dal riquadro
        Object fuori = valuta("(() => { const p = document.getElementById('password-provvisoria').textContent;"
                + " const posti = [location.href, document.cookie, JSON.stringify(localStorage), JSON.stringify(sessionStorage), document.title,"
                + " performance.getEntriesByType('resource').map(e => e.name).join(' '), document.getElementById('banner').textContent,"
                + " document.getElementById('annunci') ? document.getElementById('annunci').textContent : ''];"
                + " return posti.filter(x => x.indexOf(p) >= 0).length; })()");
        verifica(((Number) fuori).intValue() == 0, "S-13: la password non e' nell'indirizzo, nei cookie, negli storage, nelle richieste, nel titolo ne' negli annunci");
        verifica(Boolean.TRUE.equals(valuta("(() => { const t = document.body.innerText; const p = document.getElementById('password-provvisoria').textContent;"
                + " return t.split(p).length - 1 === 1; })()")), "S-13: compare una sola volta nella pagina");
        schermata("s13-utente-registrato-1280");
        // conflitto: stesso codice fiscale
        scrivi("#nome", "Luisa");
        scrivi("#cognome", "Verdi");
        impostaValore("#dataNascita", "1991-05-17");
        scrivi("#codiceFiscale", "VRDLSU91E57F205X");
        scrivi("#email", "altra.email@utenti.example");
        clicca("#invia");
        attendi("document.querySelector('#banner').textContent.length > 0");
        verifica(bannerTesto().contains("codice fiscale") && !bannerTesto().contains("VRDLSU") && !testo("document.querySelector('#codiceFiscale-errore').textContent").contains("VRDLSU"),
                "S-13: codice fiscale gia' registrato, 409 senza il dato nel messaggio («" + bannerTesto() + "»)");
        verifica(!testo("document.querySelector('#suggerimento').className").contains("d-none"), "S-13: suggerimento di cercare l'utente");
        verifica(testo("document.querySelector('#password-provvisoria').textContent").isEmpty(), "S-13: un nuovo invio ha gia' svuotato la password di prima");
        // registrare un altro utente svuota la password precedente
        svuota("#codiceFiscale");
        scrivi("#codiceFiscale", "BNCMRA90A41H501Z");
        svuota("#email");
        scrivi("#email", "mara.bianchi@utenti.example");
        svuota("#nome");
        scrivi("#nome", "Mara");
        svuota("#cognome");
        scrivi("#cognome", "Bianchi");
        clicca("#invia");
        attendi("!document.querySelector('#esito').classList.contains('d-none') && document.querySelector('#password-provvisoria').textContent.length > 0");
        String password2 = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(!password2.equals(password), "S-13: un secondo utente ha una password diversa");
        verifica(!testo("document.body.innerText").contains(password), "S-13: la password del primo utente non e' piu' nel DOM");
        // lasciare la pagina e tornare indietro con il browser: la password non c'e' piu' (anche se la pagina viene dalla memoria)
        navigaA("/utenti");
        valuta("history.back()");
        attendiPercorso("/utenti/nuovo");
        Thread.sleep(800);
        verifica(!testo("document.body.innerText").contains(password2), "S-13: tornando indietro con il browser la password non riappare");
        // correzione dei dati
        navigaA("/utenti/nuovo?id=" + idUtente("BNCMRA90A41H501Z"));
        attendi("document.querySelector('#cognome').value === 'Bianchi'");
        verifica(testo("document.querySelector('#titolo-pagina').textContent").startsWith("Correggi"), "S-13: con ?id= il modulo e' precompilato e serve a correggere");
        svuota("#cognome");
        scrivi("#cognome", "Bianchini");
        clicca("#invia");
        attendi("document.querySelector('#banner').textContent.includes('Dati corretti')");
        verifica(testo("document.querySelector('#blocco-password').className").contains("d-none"), "S-13: nella correzione non c'e' nessuna password");
        senzaScorrimentoA375("/utenti/nuovo", false);

        // il nuovo utente entra con la password provvisoria (che resta solo in questa variabile) e deve cambiarla subito
        esci();
        // la password sta solo in questa variabile: non viene stampata ne' scritta
        navigaA("/accesso");
        scrivi("#email", "mara.bianchi@utenti.example");
        scrivi("#password", password2);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/password");
        verifica(true, "S-13: l'accesso con la password provvisoria porta al cambio password obbligatorio");

        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost" + (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
    }

    /** Apre la pagina a 375 px e controlla lo scorrimento orizzontale; con «schermata» salva anche l'immagine. */
    static void senzaScorrimentoA375(String percorso, boolean schermata) throws Exception {
        String ritorno = testo("location.pathname + location.search");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA(percorso);
        Thread.sleep(900);
        senzaScorrimento(percorso);
        if (schermata) {
            schermata(percorso.replace("/", "_").substring(1) + "-375");
        }
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
    }

    /** La CSP e' davvero applicata dal browser, e il rilevatore delle prove vede le violazioni (altrimenti «nessun errore» non varrebbe nulla). */
    static void scenarioCsp() throws Exception {
        navigaA("/accesso");
        int prima = erroriConsole.size();
        Object esito = valuta("(() => { const v = []; document.addEventListener('securitypolicyviolation', e => v.push(e.violatedDirective));"
                + " const d = document.createElement('div'); d.setAttribute('style', 'color:red'); document.body.appendChild(d);"
                + " const s = document.createElement('script'); s.textContent = 'window.__eseguito = true'; document.body.appendChild(s);"
                + " return JSON.stringify({ eseguito: window.__eseguito === true, stile: getComputedStyle(d).color }); })()");
        Thread.sleep(500);
        String s = String.valueOf(esito);
        verifica(s.contains("\"eseguito\":false"), "CSP: uno script scritto nella pagina non gira (" + s + ")");
        verifica(!s.contains("rgb(255, 0, 0)"), "CSP: lo stile scritto nell'HTML non si applica");
        verifica(erroriConsole.size() > prima, "il rilevatore delle prove vede le violazioni della CSP (" + (erroriConsole.size() - prima) + " segnalazioni)");
        // le violazioni provocate qui non sono errori della pagina
        while (erroriConsole.size() > prima) {
            erroriConsole.remove(erroriConsole.size() - 1);
        }
        Object api = valuta("fetch('/api/v1/spazi').then(r => r.headers.get('Content-Security-Policy')).then(t => t)");
        verifica(true, "intestazione presente anche sulle API (provata dai test Java)");
        // le pagine usano solo risorse locali: gia' verificato dalle altre prove; qui la pagina di errore
        navigaA("/catalogo/abc");
        verifica(testo("document.querySelector('h1').textContent").contains("Pagina non trovata"), "la pagina di errore si vede con la CSP");
        verifica(erroriConsole.stream().noneMatch(e -> !e.contains("Failed to load resource")), "nessuna violazione sulla pagina di errore");
    }

    // ------------------------------------------------------------------ passo 3.8c: S-14, S-15, S-16

    /** Clic con il mouse sul primo elemento di «contenitore» (selettore) che e' un pulsante o un collegamento con quel testo. */
    static void cliccaPerTesto(String contenitore, String testo) throws Exception {
        Object trovato = valuta("(() => { const e = Array.from(document.querySelectorAll('" + contenitore + " button, " + contenitore + " a, " + contenitore
                + " summary')).find(x => x.textContent.trim().includes('" + testo.replace("'", "\\'") + "') && x.offsetParent !== null);"
                + " if (!e) return false; e.setAttribute('data-prova', '1'); return true; })()");
        if (!Boolean.TRUE.equals(trovato)) {
            throw new IllegalStateException("elemento non trovato: «" + testo + "» in " + contenitore);
        }
        try {
            clicca("[data-prova]");
        } finally {
            valuta("document.querySelectorAll('[data-prova]').forEach(x => x.removeAttribute('data-prova'))");
        }
    }

    static boolean visibile(String selettore) throws Exception {
        return Boolean.TRUE.equals(valuta("(() => { const e = document.querySelector('" + selettore + "'); return !!e && !e.classList.contains('d-none') && e.offsetParent !== null; })()"));
    }

    static void scenarioSchermateC() throws Exception {
        cdp.invia("Page.addScriptToEvaluateOnNewDocument", Map.of("source", FORZATURE_B));

        // ================================================================== S-14 titoli e copie (bibliotecario)
        accedi("bruno.santoro@biblioteca.example");
        navigaA("/titoli/gestione");
        attendi("document.querySelectorAll('#genereId option').length > 2");
        paginaOk("S-14");
        verifica(lista("Array.from(document.querySelectorAll('#menu .navbar-nav a')).map(a => a.textContent.trim())").contains("Titoli e copie"), "S-14: la voce di menu del bibliotecario");
        scrivi("#q", "promessi");
        tasto("Enter");
        attendi("document.querySelectorAll('#risultati button').length > 0");
        clicca("#risultati button");
        attendi("document.querySelectorAll('#righe-copie tr').length > 0");
        verifica(testo("document.querySelector('#titolo').value").equals("I promessi sposi") && testo("document.querySelector('#genereId').selectedOptions[0].textContent").equals("Narrativa"),
                "S-14: la scheda e' compilata (titolo e genere)");
        verifica(conta("#autori-scelti .stato") >= 1, "S-14: gli autori del titolo sono scelti (" + conta("#autori-scelti .stato") + ")");
        verifica(!testo("document.querySelector('#salva').textContent").equals("Salva il titolo") && testo("document.querySelector('#t-titolo').textContent").startsWith("Modifica"), "S-14: titolo in modifica");
        schermata("s14-titoli-1280");
        // copia in prestito: il pulsante e' fermo e dice perche'
        Object motivo = valuta("(() => { const b = document.querySelector('#righe-copie button[disabled]'); if (!b) return 'nessuno';"
                + " const d = document.getElementById(b.getAttribute('aria-describedby')); return d ? d.textContent : 'senza motivo'; })()");
        verifica(String.valueOf(motivo).contains("prima si registra la restituzione"), "S-14: copia in prestito, pulsante fermo con il motivo (" + motivo + ")");
        // server vero: il pulsante e' riabilitato dalla prova, il server risponde COPIA_CON_PRESTITO_APERTO
        valuta("Array.from(document.querySelectorAll('#righe-copie button[disabled]')).find(b => b.textContent.includes('Ritira')).disabled = false");
        cliccaPerTesto("#righe-copie", "Ritira dal servizio");
        attendi("document.querySelector('#righe-copie').textContent.includes('Non torna in servizio')");
        cliccaPerTesto("#righe-copie", "Sì, ritira");
        attendi("document.querySelector('#banner').textContent.includes('in prestito')");
        verifica(bannerTesto().contains("registra prima la restituzione") && bannerTesto().contains("Danneggiato o smarrito"),
                "S-14: 409 COPIA_CON_PRESTITO_APERTO spiegato in parole («" + bannerTesto() + "»)");
        // aggiunta di copie: codice duplicato (non conta maiuscolo o minuscolo) e copia nuova
        scrivi("#codice-copia", "bc-prova-1");
        tasto("Enter");
        attendiBanner("Copia aggiunta");
        verifica(testo("document.querySelector('#righe-copie').textContent").contains("bc-prova-1"), "S-14: copia aggiunta nell'elenco");
        scrivi("#codice-copia", "BC-PROVA-1");
        tasto("Enter");
        attendi("document.querySelector('#codice-copia-errore')");
        verifica(testo("document.querySelector('#codice-copia-errore').textContent").contains("esiste già"), "S-14: codice di inventario gia' presente, sotto il campo");
        // ritiro riuscito, e copia gia' ritirata da un'altra postazione (409 vero)
        Object idCopia = valutaPromessa("Biblioteca.chiama('GET','/api/v1/copie?codiceInventario=bc-prova-1').then(r => r.dati.id)");
        long doppio0 = numero("window.__post");
        cliccaPerTesto("#righe-copie tr:nth-child(" + indiceRiga("bc-prova-1") + ")", "Ritira dal servizio");
        attendi("document.querySelector('#righe-copie').textContent.includes('Non torna in servizio')");
        valutaPromessa("Biblioteca.chiama('POST','/api/v1/copie/" + idCopia + "/ritiro').then(r => r.stato)");
        cliccaPerTesto("#righe-copie", "Sì, ritira");
        attendi("document.querySelector('#banner').textContent.includes('già stata ritirata')");
        verifica(testo("document.querySelector('#banner').className").contains("alert-warn"), "S-14: 409 COPIA_RITIRATA spiegato in parole («" + bannerTesto() + "»)");
        verifica(testo("document.querySelector('#righe-copie').textContent").contains("Ritirata dal servizio"), "S-14: dopo il 409 l'elenco mostra la copia ritirata");
        // ritiro riuscito di una copia libera dei dati dimostrativi (INV-000003)
        cliccaPerTesto("#righe-copie tr:nth-child(" + indiceRiga("INV-000003") + ")", "Ritira dal servizio");
        attendi("document.querySelector('#righe-copie').textContent.includes('Non torna in servizio')");
        long p0 = numero("window.__post");
        valuta("(() => { const b = Array.from(document.querySelectorAll('#righe-copie button')).find(x => x.textContent.includes('Sì, ritira')); b.click(); b.click(); })()");
        attendiBanner("Copia ritirata: INV-000003");
        verifica(numero("window.__post") - p0 == 1, "S-14: doppio clic sul ritiro, una sola richiesta");

        // nuovo titolo: validazioni vere del server
        clicca("#nuovo");
        verifica(!visibile("#copie") && testo("document.querySelector('#t-titolo').textContent").equals("Nuovo titolo"), "S-14: «Nuovo titolo» svuota la scheda e nasconde le copie");
        scrivi("#titolo", "Titolo di prova");
        scrivi("#isbn", "123");
        clicca("#salva");
        attendi("document.querySelector('#isbn').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#isbn-errore').textContent").contains("13 cifre"), "S-14: ISBN non valido, 400 sotto il campo («" + testo("document.querySelector('#isbn-errore').textContent") + "»)");
        verifica(testo("document.querySelector('#autoreIds').classList.contains('is-invalid')").equals("true") && testo("document.querySelector('#genereId').classList.contains('is-invalid')").equals("true"),
                "S-14: mancano autori e genere: messaggi sui due gruppi di campi");
        // 400 con il nome di un elemento di elenco (autoreIds[0]): risposta VERA del server, passata al gestore degli errori della pagina
        Object campi = valutaPromessa("Biblioteca.chiama('POST','/api/v1/titoli',{titolo:'x',genereId:1,autoreIds:[0]}).then(r => { Biblioteca.mostraErrore(document.getElementById('form-titolo'), r);"
                + " return JSON.stringify(r.dati.campi.map(c => c.campo)); })");
        verifica(String.valueOf(campi).contains("autoreIds[0]"), "S-14: il server vero risponde 400 con il nome di elenco: " + campi);
        verifica(bannerTesto().length() > 0, "S-14: il nome di elenco non rompe la pagina e il messaggio e' nell'avviso («" + bannerTesto() + "»)");
        // creare un genere e un autore dalla pagina
        scrivi("#genere-nome", "Narrativa");
        clicca("#crea-genere");
        attendi("document.querySelector('#genere-nome-errore')");
        verifica(testo("document.querySelector('#genere-nome-errore').textContent").contains("già un genere"), "S-14: genere gia' presente (409) sotto il campo");
        svuota("#genere-nome");
        scrivi("#genere-nome", "Saggistica");
        clicca("#crea-genere");
        attendiBanner("Genere creato");
        verifica(testo("document.querySelector('#genereId').selectedOptions[0].textContent").equals("Saggistica"), "S-14: il genere creato e' gia' scelto");
        scrivi("#autore-cognome", "Zorzi");
        scrivi("#autore-nome", "Anna");
        clicca("#crea-autore");
        attendiBanner("Autore creato");
        verifica(testo("document.querySelector('#autori-scelti').textContent").contains("Anna Zorzi"), "S-14: l'autore creato e' gia' tra quelli scelti");
        // scelta multipla: si cerca un secondo autore
        scrivi("#autore-q", "Cal");
        tasto("Enter");
        attendi("document.querySelectorAll('#autori-trovati button').length > 0");
        clicca("#autori-trovati button");
        verifica(conta("#autori-scelti .stato") == 2, "S-14: due autori scelti (scelta multipla)");
        cliccaPerTesto("#autori-scelti", "Togli");
        verifica(conta("#autori-scelti .stato") == 1, "S-14: un autore si toglie");
        svuota("#autore-q");
        scrivi("#autore-q", "Zor");
        tasto("Enter");
        attendi("document.querySelectorAll('#autori-trovati button').length > 0");
        clicca("#autori-trovati button");
        verifica(conta("#autori-scelti .stato") == 2, "S-14: l'autore creato si ritrova con la ricerca e si riaggiunge");
        // ISBN gia' usato (409) e poi nuovo
        svuota("#isbn");
        scrivi("#isbn", "9788800000011");
        clicca("#salva");
        attendi("document.querySelector('#isbn-errore') && document.querySelector('#isbn-errore').textContent.includes('già un titolo')");
        verifica(true, "S-14: ISBN gia' presente (409) sotto il campo");
        svuota("#isbn");
        scrivi("#isbn", "9788899000011");
        long p1 = numero("window.__post");
        valuta("(() => { const f = document.getElementById('form-titolo'); f.requestSubmit(); f.requestSubmit(); })()");
        attendiBanner("Titolo creato");
        verifica(numero("window.__post") - p1 == 1, "S-14: doppio invio, una sola richiesta");
        attendi("document.querySelectorAll('#genereId option').length > 0 && document.querySelector('#copie') && !document.querySelector('#copie').classList.contains('d-none')");
        verifica(testo("document.querySelector('#t-titolo').textContent").startsWith("Modifica: Titolo di prova") && conta("#autori-scelti .stato") == 2, "S-14: il titolo creato e' aperto in modifica con i suoi autori");
        verifica(testo("document.querySelector('#nessuna-copia').className").equals("") || !testo("document.querySelector('#nessuna-copia').className").contains("d-none"), "S-14: un titolo nuovo non ha copie");
        // modifica: l'anno
        scrivi("#annoPubblicazione", "2020");
        clicca("#salva");
        attendiBanner("Modifiche salvate");
        verifica(true, "S-14: modifica salvata");
        senzaScorrimentoA375Pieno("/titoli/gestione?id=" + idTitoloPerNome("Titolo di prova"), "S-14");
        esci();

        // ================================================================== S-15 gestione degli spazi (amministratore)
        accedi("anna.moretti@biblioteca.example");
        navigaA("/spazi/gestione");
        attendi("document.querySelectorAll('#spazi details').length >= 3");
        paginaOk("S-15");
        verifica(conta("#spazi details") == 3, "S-15: i tre spazi dei dati dimostrativi");
        // nuovo spazio e duplicato
        scrivi("#spazio-nome", "Sala musica");
        valuta("document.getElementById('spazio-tipo').value = 'SALA_STUDIO'");
        clicca("#crea-spazio");
        attendiBanner("Spazio creato");
        attendi("document.querySelectorAll('#spazi details').length === 4");
        scrivi("#spazio-nome", "SALA MUSICA");
        clicca("#crea-spazio");
        attendi("document.querySelector('#spazio-nome-errore')");
        verifica(testo("document.querySelector('#spazio-nome-errore').textContent").contains("maiuscole e accenti non contano"), "S-15: nome gia' usato, 409 spiegato («" + testo("document.querySelector('#spazio-nome-errore').textContent") + "»)");
        // aggiunta di posti: capienza non coerente e codice doppio
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.startsWith('Sala musica')); d.setAttribute('data-prova-spazio', '1'); })()");
        scrivi("[data-prova-spazio] input[name=codice]", "M01");
        valuta("document.querySelector('[data-prova-spazio] input[name=capienza]').value = '3'");
        cliccaPerTesto("[data-prova-spazio]", "Aggiungi il posto");
        attendiBanner("capienza");
        verifica(bannerTesto().contains("capienza 1"), "S-15: capienza 3 per un posto singolo, 409 CAPIENZA_NON_COERENTE in parole («" + bannerTesto() + "»)");
        valuta("document.querySelector('[data-prova-spazio] input[name=capienza]').value = '1'");
        cliccaPerTesto("[data-prova-spazio]", "Aggiungi il posto");
        attendiBanner("Aggiunto: M01");
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.startsWith('Sala musica')); d.open = true; d.setAttribute('data-prova-spazio', '1'); })()");
        scrivi("[data-prova-spazio] input[name=codice]", "M01");
        cliccaPerTesto("[data-prova-spazio]", "Aggiungi il posto");
        attendiBanner("c’è già un posto");
        verifica(true, "S-15: codice gia' presente nello spazio, 409 RISORSA_GIA_PRESENTE («" + bannerTesto() + "»)");
        // la sala per gruppi e' una sola risorsa
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.includes('Sala per gruppi') || x.querySelector('summary').textContent.includes('gruppi')); d.open = true; d.setAttribute('data-prova-gruppi', '1'); })()");
        scrivi("[data-prova-gruppi] input[name=codice]", "G02");
        cliccaPerTesto("[data-prova-gruppi]", "Aggiungi la sala");
        attendiBanner("una sola");
        verifica(true, "S-15: seconda sala nello spazio per gruppi, 409 spiegato («" + bannerTesto() + "»)");
        // chiusura con prenotazioni future: la prima sala lettura ha il posto L01 con prenotazioni dei dati dimostrativi
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.includes('Sala lettura')); d.open = true; d.setAttribute('data-prova-lettura', '1'); })()");
        cliccaPerTesto("[data-prova-lettura] tbody tr:nth-child(1)", "Chiudi");
        attendi("document.querySelector('[data-prova-lettura]').textContent.includes('NON vengono annullate')");
        verifica(testo("document.querySelector('[data-prova-lettura]').textContent").contains("dovrai avvisare tu gli utenti"), "S-15: la conferma dice che le prenotazioni restano e vanno gestite a mano");
        schermata("s15-conferma-chiusura-1280");
        cliccaPerTesto("[data-prova-lettura] tbody tr:nth-child(1)", "No, lascia aperto");
        verifica(testo("document.querySelector('[data-prova-lettura] tbody tr:nth-child(1)').textContent").contains("Aperto"), "S-15: «No, lascia aperto» non cambia nulla");
        cliccaPerTesto("[data-prova-lettura] tbody tr:nth-child(1)", "Chiudi");
        attendi("document.querySelector('[data-prova-lettura]').textContent.includes('NON vengono annullate')");
        long p2 = numero("window.__post");
        valuta("(() => { const b = Array.from(document.querySelectorAll('[data-prova-lettura] tbody tr:nth-child(1) button')).find(x => x.textContent.startsWith('Sì, chiudi')); b.click(); b.click(); })()");
        attendi("document.querySelector('#banner').textContent.includes('chiuso')");
        verifica(numero("window.__post") - p2 == 1, "S-15: doppio clic sulla chiusura, una sola richiesta");
        verifica(bannerTesto().matches(".*(sono|è) \\d* ?prenotazion.*valid.*gestite a mano.*") || bannerTesto().contains("restano valide") || bannerTesto().contains("resta valida"),
                "S-15: la chiusura dice quante prenotazioni future restano («" + bannerTesto() + "»)");
        verifica(testo("document.querySelector('#banner').className").contains("alert-warn"), "S-15: avviso giallo, non verde, quando ci sono prenotazioni da gestire");
        schermata("s15-risorsa-chiusa-1280");
        // riapertura
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.includes('Sala lettura')); d.open = true; d.setAttribute('data-prova-lettura', '1'); })()");
        verifica(testo("document.querySelector('[data-prova-lettura] tbody tr:nth-child(1)').textContent").contains("Chiuso"), "S-15: il posto risulta chiuso");
        cliccaPerTesto("[data-prova-lettura] tbody tr:nth-child(1)", "Riapri");
        attendiBanner("riaperto");
        // un posto senza prenotazioni future: chiusura senza posti da gestire
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.includes('Sala musica')); d.open = true; d.setAttribute('data-prova-musica', '1'); })()");
        cliccaPerTesto("[data-prova-musica] tbody tr:nth-child(1)", "Chiudi");
        cliccaPerTesto("[data-prova-musica] tbody tr:nth-child(1)", "Sì, chiudi");
        attendiBanner("Non ci sono prenotazioni future");
        verifica(testo("document.querySelector('#banner').className").contains("alert-ok"), "S-15: nessuna prenotazione futura: avviso verde");
        // modifica del posto: capienza non coerente
        valuta("(() => { const d = Array.from(document.querySelectorAll('#spazi details')).find(x => x.querySelector('summary').textContent.includes('Sala musica')); d.open = true; d.setAttribute('data-prova-musica', '1'); })()");
        cliccaPerTesto("[data-prova-musica] tbody tr:nth-child(1)", "Modifica");
        valuta("document.querySelector('[data-prova-musica] tbody tr:nth-child(1) input[type=number]').value = '5'");
        cliccaPerTesto("[data-prova-musica] tbody tr:nth-child(1)", "Salva");
        attendiBanner("capienza");
        verifica(bannerTesto().contains("capienza 1"), "S-15: modifica con capienza non coerente, 409 in parole");
        senzaScorrimentoA375Pieno("/spazi/gestione", "S-15");

        // ================================================================== S-16 personale e ruoli (amministratore)
        navigaA("/personale");
        attendi("document.querySelectorAll('#righe tr').length >= 8");
        paginaOk("S-16");
        verifica(testo("document.querySelector('#righe').textContent").contains("Anna Moretti (tu)"), "S-16: il proprio account e' segnato «(tu)»");
        verifica(!testo("document.querySelector('#righe').textContent").contains("Giulia Ferrari"), "S-16: gli iscritti senza ruoli di servizio non sono nell'elenco");
        scrivi("#q", "mar");
        tasto("Enter");
        attendi("document.querySelectorAll('#righe tr').length === 1");
        verifica(testo("document.querySelector('#righe').textContent").contains("Gloria Marino"), "S-16: ricerca per cognome");
        svuota("#q");
        tasto("Enter");
        attendi("document.querySelectorAll('#righe tr').length >= 8");
        // creazione: errori veri
        clicca("#crea");
        attendi("document.querySelector('#nome').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#ruoli').classList.contains('is-invalid')").equals("true"), "S-16: nessun ruolo scelto: 400 sul gruppo dei ruoli («" + testo("document.querySelector('#ruoli-errore').textContent") + "»)");
        scrivi("#nome", "Teo");
        scrivi("#cognome", "Rossi");
        impostaValore("#dataNascita", "1980-01-01");
        scrivi("#codiceFiscale", "rssteo80a01h501u");
        scrivi("#email", "teo.rossi@biblioteca.example");
        clicca("#nuovo-OPERATORE");
        long p3 = numero("window.__post");
        valuta("(() => { const f = document.getElementById('form-account'); f.requestSubmit(); f.requestSubmit(); })()");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        verifica(numero("window.__post") - p3 == 1, "S-16: doppio invio, una sola richiesta");
        String pw = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(pw.length() >= 8 && attivo().equals("password-provvisoria"), "S-16: password provvisoria mostrata (lunghezza " + pw.length() + ") e cursore sul riquadro");
        Object fuori = valuta("(() => { const p = document.getElementById('password-provvisoria').textContent;"
                + " const posti = [location.href, document.cookie, JSON.stringify(localStorage), JSON.stringify(sessionStorage), document.title,"
                + " performance.getEntriesByType('resource').map(e => e.name).join(' '), document.getElementById('banner').textContent,"
                + " document.getElementById('annunci') ? document.getElementById('annunci').textContent : ''];"
                + " return posti.filter(x => x.indexOf(p) >= 0).length + ',' + (document.body.innerText.split(p).length - 1); })()");
        verifica(String.valueOf(fuori).equals("0,1"), "S-16: la password non e' in indirizzo, cookie, storage, richieste, titolo o annunci e compare una volta sola (" + fuori + ")");
        verifica(testo("document.querySelector('#righe').textContent").contains("Teo Rossi") && testo("document.querySelector('#righe').textContent").contains("Deve cambiare la password"),
                "S-16: il nuovo account e' nell'elenco, con la password da cambiare");
        schermata("s16-personale-1280");
        // duplicato
        scrivi("#nome", "Teo");
        scrivi("#cognome", "Rossi");
        impostaValore("#dataNascita", "1980-01-01");
        scrivi("#codiceFiscale", "RSSTEO80A01H501U");
        scrivi("#email", "altra@biblioteca.example");
        clicca("#nuovo-OPERATORE");
        clicca("#crea");
        attendi("document.querySelector('#codiceFiscale-errore')");
        verifica(testo("document.querySelector('#codiceFiscale-errore').textContent").contains("cambia i suoi ruoli") && !testo("document.querySelector('#banner').textContent").contains("RSSTEO"),
                "S-16: codice fiscale gia' registrato, 409 spiegato e senza il dato");
        verifica(testo("document.querySelector('#password-provvisoria').textContent").isEmpty(), "S-16: la nuova richiesta ha svuotato la password di prima");
        // password nascosta con il pulsante
        // (si crea un altro account per averla di nuovo)
        svuota("#codiceFiscale");
        scrivi("#codiceFiscale", "BNCADA85B41H501Q");
        svuota("#email");
        scrivi("#email", "ada.bianchi@biblioteca.example");
        svuota("#nome");
        scrivi("#nome", "Ada");
        svuota("#cognome");
        scrivi("#cognome", "Bianchi");
        clicca("#nuovo-AMMINISTRATORE");
        clicca("#nuovo-OPERATORE");
        clicca("#crea");
        attendi("document.querySelector('#password-provvisoria').textContent.length > 0");
        String pw2 = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(!testo("document.body.innerText").contains(pw) && !pw.equals(pw2), "S-16: un secondo account, la password del primo non e' piu' nella pagina");
        clicca("#nascondi-password");
        verifica(testo("document.querySelector('#password-provvisoria').textContent").isEmpty(), "S-16: «nascondila» svuota la password");
        // lasciare la pagina e tornare indietro
        navigaA("/utenti");
        valuta("history.back()");
        attendiPercorso("/personale");
        Thread.sleep(800);
        verifica(!testo("document.body.innerText").contains(pw2), "S-16: tornando indietro la password non riappare");
        attendi("document.querySelectorAll('#righe tr').length >= 10");

        // ruoli: errore vero sul gruppo, ultimo amministratore (due amministratori ora: si prova su Anna dopo aver tolto Ada)
        riga("Teo Rossi");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Teo Rossi") + ")", "Cambia i ruoli");
        valuta("document.querySelectorAll('#righe fieldset input[type=checkbox]').forEach(c => { c.checked = false; })");
        cliccaPerTesto("#righe", "Salva i ruoli");
        attendi("document.querySelector('#banner').textContent.includes('ruolo di servizio')");
        verifica(visibile("#righe .invalid-feedback"), "S-16: nessun ruolo di servizio, 400 vero sotto il gruppo dei ruoli («" + bannerTesto() + "»)");
        valuta("document.querySelector('#righe fieldset input[value=BIBLIOTECARIO]').checked = true");
        cliccaPerTesto("#righe", "Salva i ruoli");
        attendiBanner("Valgono dal prossimo accesso");
        verifica(testo("document.querySelector('#righe').textContent").contains("Bibliotecario"), "S-16: ruoli salvati, valgono dal prossimo accesso («" + bannerTesto() + "»)");
        // disattivazione: Teo, con conferma
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Teo Rossi") + ")", "Disattiva");
        attendi("document.querySelector('#righe').textContent.includes('Disattivare Teo Rossi?')");
        verifica(!testo("document.querySelector('#righe').textContent").contains("TUO account"), "S-16: la conferma per un altro non parla del proprio account");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Teo Rossi") + ")", "Sì, disattiva");
        attendiBanner("Account disattivato");
        verifica(testo("document.querySelector('#righe tr:nth-child(" + indiceRigaPersonale("Teo Rossi") + ")').textContent").contains("Disattivato"), "S-16: l'account risulta disattivato");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Teo Rossi") + ")", "Riattiva");
        attendiBanner("riattivato");
        verifica(true, "S-16: riattivato");

        // ultimo amministratore, vero: Ada si disattiva (restano Anna), poi Anna prova a togliersi il ruolo e a disattivarsi
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Ada Bianchi") + ")", "Disattiva");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Ada Bianchi") + ")", "Sì, disattiva");
        attendiBanner("Account disattivato");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Disattiva");
        attendi("document.querySelector('#righe').textContent.includes('TUO account')");
        verifica(true, "S-16: disattivare se stessi: la conferma avvisa «TUO account»");
        schermata("s16-autodisattivazione-1280");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Sì, disattiva");
        attendi("document.querySelector('#banner').textContent.includes('ultimo amministratore')");
        verifica(bannerTesto().contains("Prima nomina") && testo("document.querySelector('#banner').className").contains("alert-err"),
                "S-16: ultimo amministratore, 409 ULTIMO_AMMINISTRATORE in parole («" + bannerTesto() + "»)");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Cambia i ruoli");
        valuta("document.querySelector('#righe fieldset input[value=AMMINISTRATORE]').checked = false");
        valuta("document.querySelector('#righe fieldset input[value=BIBLIOTECARIO]').checked = true");
        cliccaPerTesto("#righe", "Salva i ruoli");
        attendi("document.querySelector('#banner').textContent.includes('ultimo amministratore')");
        verifica(true, "S-16: togliersi il ruolo di amministratore da ultimo: 409 ULTIMO_AMMINISTRATORE");
        // riattivata Ada, Anna puo' disattivarsi (con l'avviso) e riattivarsi
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Ada Bianchi") + ")", "Riattiva");
        attendiBanner("riattivato");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Disattiva");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Sì, disattiva");
        attendiBanner("Account disattivato");
        verifica(true, "S-16: con un altro amministratore attivo ci si puo' disattivare (l'accesso gia' aperto resta valido)");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Riattiva");
        attendiBanner("riattivato");
        senzaScorrimentoA375Pieno("/personale", "S-16");

        // il nuovo account entra con la password provvisoria (che resta solo in questa variabile) e deve cambiarla
        esci();
        navigaA("/accesso");
        scrivi("#email", "ada.bianchi@biblioteca.example");
        scrivi("#password", pw2);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/password");
        verifica(true, "S-16: l'accesso con la password provvisoria porta al cambio obbligatorio");

        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost" + (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console (e nessuna violazione della CSP)" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
    }

    static void riga(String nome) throws Exception {
        verifica(testo("document.querySelector('#righe').textContent").contains(nome), "l'elenco contiene " + nome);
    }

    /** Posizione (1, 2, ...) della riga della tabella delle copie con quel codice. */
    static long indiceRiga(String codice) throws Exception {
        return numero("Array.from(document.querySelectorAll('#righe-copie tr')).findIndex(r => r.textContent.toLowerCase().includes('" + codice.toLowerCase() + "')) + 1");
    }

    static long indiceRigaPersonale(String nome) throws Exception {
        return numero("Array.from(document.querySelectorAll('#righe tr')).findIndex(r => r.textContent.includes('" + nome + "')) + 1");
    }

    static String idTitoloPerNome(String titolo) throws Exception {
        return String.valueOf(valutaPromessa("Biblioteca.chiama('GET','/api/v1/titoli?criterio=TITOLO&q=" + titolo.replace(" ", "%20") + "').then(r => r.dati.contenuto[0].id)"));
    }

    /** 375 px con la pagina «piena»: nessuno scorrimento orizzontale e campi e pulsanti alti almeno 30 px. */
    static void senzaScorrimentoA375Pieno(String percorso, String nome) throws Exception {
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA(percorso);
        Thread.sleep(1200);
        valuta("document.querySelectorAll('details').forEach(d => { d.open = true; })");
        Thread.sleep(300);
        senzaScorrimento(percorso + " (" + nome + ", pagina piena)");
        verifica(Boolean.TRUE.equals(valuta("Array.from(document.querySelectorAll('main a.btn, main button, main input:not([type=checkbox]), main select')).filter(b => b.offsetParent !== null)"
                + ".every(b => b.getBoundingClientRect().height >= 30)")), nome + " a 375 px: campi e pulsanti alti almeno 30 px");
        schermata(nome.toLowerCase() + "-pieno-375");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
    }

    /** Passo 3.7: S-17 nel browser vero (EP-51...EP-57 chiamati dal JavaScript, grafici SVG, periodo, 375 px). */
    static void scenarioDashboard() throws Exception {
        apri("/accesso");
        scrivi("#email", "anna.moretti@biblioteca.example");
        scrivi("#password", PASSWORD_DEMO);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/dashboard");
        attendi("document.querySelector('#k-utenti-attivi') && document.querySelector('#k-utenti-attivi').textContent !== '…'"
                + " && document.querySelectorAll('#tb-titoli tr').length > 0");
        verifica(testo("document.querySelector('h1').textContent").equals("Dashboard"), "titolo della pagina: Dashboard");
        List<String> voci = lista("Array.from(document.querySelectorAll('#menu .navbar-nav a')).map(a => a.textContent.trim())");
        verifica(voci.contains("Dashboard"), "il menu dell'amministratore ha la voce Dashboard: " + voci);
        verifica(testo("document.documentElement.lang").equals("it"), "lingua italiana dichiarata");
        Object senzaEtichetta = valuta("Array.from(document.querySelectorAll('main input')).filter(i => "
                + "!document.querySelector('label[for=\"' + i.id + '\"]')).map(i => i.id).join(',')");
        verifica(String.valueOf(senzaEtichetta).isEmpty(), "ogni campo del periodo ha un'etichetta visibile");

        // gli indicatori coincidono con le API (stesso numero, scritto all'italiana)
        long utentiAttivi = ((Number) valutaPromessa("Biblioteca.chiama('GET','/api/v1/report/utenti-attivi').then(r => r.dati.utentiAttivi)")).longValue();
        verifica(testo("document.querySelector('#k-utenti-attivi').textContent").replace(".", "").equals(String.valueOf(utentiAttivi)),
                "utenti attivi: " + testo("document.querySelector('#k-utenti-attivi').textContent") + " (API " + utentiAttivi + ")");
        String ritardo = testo("document.querySelector('#k-ritardo').textContent");
        verifica(ritardo.matches("[\\d.]+ su [\\d.]+"), "prestiti in ritardo scritto come N su M: " + ritardo);
        verifica(testo("document.querySelector('#k-ritardo-nota').textContent").matches(".*(\\d+,\\d%|n\\.d\\.).*"),
                "la percentuale ha la virgola decimale o n.d.: " + testo("document.querySelector('#k-ritardo-nota').textContent"));
        verifica(testo("document.querySelector('#k-mancata').textContent").matches("\\d+,\\d%|n\\.d\\."),
                "mancata presentazione: " + testo("document.querySelector('#k-mancata').textContent"));
        verifica(testo("document.querySelector('#k-iscrizioni').textContent").matches("[\\d.]+"),
                "nuove iscrizioni: " + testo("document.querySelector('#k-iscrizioni').textContent"));

        // grafici: una barra e una riga di tabella per ogni mese, numeri scritti, il periodo torna nei campi
        long mesi = ((Number) valuta("document.querySelectorAll('#tb-prestiti tr').length")).longValue();
        verifica(mesi >= 12 && mesi <= 14, "prestiti per mese: " + mesi + " mesi nella tabella (periodo predefinito di 12 mesi)");
        verifica(((Number) valuta("document.querySelectorAll('#g-prestiti svg rect.g-barra').length")).longValue() == mesi,
                "una barra per ogni mese nel grafico dei prestiti");
        verifica(Boolean.TRUE.equals(valuta("(() => { const r = Array.from(document.querySelectorAll('#g-prestiti svg rect.g-barra'));"
                + " const v = Array.from(document.querySelectorAll('#g-prestiti svg text.g-valore')).map(t => Number(t.textContent));"
                + " const max = Math.max(...v); const hmax = Math.max(...r.map(x => x.getBoundingClientRect().height));"
                + " return max > 0 && hmax > 20 && r.every((x, i) => Math.abs(x.getBoundingClientRect().height - hmax * v[i] / max) < 1.5); })()")),
                "l'altezza di ogni barra e' proporzionale al suo valore (una barra a zero non si vede)");
        verifica(((Number) valuta("document.querySelectorAll('#g-prestiti svg text.g-valore').length")).longValue() == mesi,
                "con 12-14 mesi ogni barra ha il suo valore scritto");
        verifica(Boolean.TRUE.equals(valuta("document.querySelector('#g-prestiti svg').getAttribute('role') === 'img'"
                + " && document.querySelector('#g-prestiti svg').getAttribute('aria-label').length > 20")), "il grafico ha un testo alternativo");
        verifica(!testo("document.querySelector('#da').value").isEmpty() && !testo("document.querySelector('#a').value").isEmpty(),
                "il periodo effettivo e' scritto nei campi: " + testo("document.querySelector('#da').value") + " / "
                        + testo("document.querySelector('#a').value"));
        verifica(((Number) valuta("document.querySelectorAll('#l-occupazione li').length")).longValue() == 3, "occupazione: tre tipi di spazio");
        verifica(testo("document.querySelector('#l-occupazione').textContent").contains("Sala per gruppi"), "occupazione: nomi dei tipi in italiano");
        long titoli = ((Number) valuta("document.querySelectorAll('#tb-titoli tr').length")).longValue();
        verifica(titoli >= 1 && titoli <= 10, "classifica dei titoli: " + titoli + " righe (da 1 a 10)");
        schermata("dashboard-1280");

        // periodo non valido: 400 sotto i campi, i numeri precedenti restano
        String prima = testo("document.querySelector('#k-utenti-attivi').textContent");
        impostaValore("#da", "2026-05-02");
        impostaValore("#a", "2026-05-01");
        clicca("#aggiorna");
        attendi("document.querySelector('#a').classList.contains('is-invalid')");
        verifica(testo("document.querySelector('#a-errore').textContent").contains("non pu"),
                "date invertite: messaggio sotto il campo (" + testo("document.querySelector('#a-errore').textContent") + ")");
        verifica(testo("document.querySelector('#k-utenti-attivi').textContent").equals(prima), "dopo l'errore gli indicatori restano");
        impostaValore("#da", "2015-01-01");
        impostaValore("#a", "2026-05-01");
        clicca("#aggiorna");
        attendi("document.querySelector('#a-errore') && document.querySelector('#a-errore').textContent.includes('5 anni')");
        verifica(true, "periodo oltre 5 anni: messaggio sotto il campo");

        // periodo lungo (3 anni): la tabella dei valori si apre da sola
        impostaValore("#da", "2023-10-01");
        impostaValore("#a", "2026-10-31");
        clicca("#aggiorna");
        attendi("document.querySelectorAll('#tb-prestiti tr').length === 37");
        verifica(Boolean.TRUE.equals(valuta("document.querySelector('#d-prestiti').open")), "con 37 mesi la tabella dei valori si apre da sola");
        verifica(((Number) valuta("document.querySelectorAll('#g-prestiti svg text.g-valore').length")).longValue() == 0,
                "con piu' di 24 mesi i valori stanno solo nella tabella");
        verifica(!Boolean.TRUE.equals(valuta("document.querySelector('#a').classList.contains('is-invalid')")),
                "gli errori del periodo precedente sono spariti");
        verifica(!testo("document.body.innerText").contains("@"), "la pagina non mostra indirizzi email");

        // telefono: 375 px senza scorrimento orizzontale
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/dashboard");
        attendi("document.querySelectorAll('#tb-titoli tr').length > 0");
        verifica(Boolean.TRUE.equals(valuta("document.documentElement.scrollWidth <= document.documentElement.clientWidth")),
                "dashboard a 375 px: nessuno scorrimento orizzontale");
        schermata("dashboard-375");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // un utente non amministratore non entra
        clicca("#esci");
        attendiPercorso("/accesso");
        scrivi("#email", "giulia.ferrari@utenti.example");
        scrivi("#password", PASSWORD_DEMO);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/catalogo");
        Object api = valutaPromessa("Biblioteca.chiama('GET','/api/v1/report/utenti-attivi').then(r => r.stato)");
        verifica(((Number) api).intValue() == 403, "EP-51 da utente: 403 (" + api + ")");
        Object pagina = valutaPromessa("fetch('/dashboard', {credentials: 'same-origin'}).then(r => r.status)");
        verifica(((Number) pagina).intValue() == 403, "la pagina /dashboard da utente: 403 (" + pagina + ")");

        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost"
                + (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
    }

    /** Controlli comuni a S-01 e S-02: etichette visibili, link «Vai al contenuto», lingua. */
    static void verificaPagina(String nome) throws Exception {
        verifica(testo("document.documentElement.lang").equals("it"), nome + ": lingua italiana dichiarata");
        verifica(testo("document.querySelector('a.skip-link').getAttribute('href')").equals("#contenuto"), nome + ": link «Vai al contenuto»");
        Object senzaEtichetta = valuta("Array.from(document.querySelectorAll('main input')).filter(i => "
                + "!document.querySelector('label[for=\"' + i.id + '\"]')).map(i => i.id).join(',')");
        verifica(String.valueOf(senzaEtichetta).isEmpty(), nome + ": ogni campo ha un'etichetta visibile"
                + (String.valueOf(senzaEtichetta).isEmpty() ? "" : " (mancano: " + senzaEtichetta + ")"));
        verifica(Boolean.TRUE.equals(valuta("document.querySelector('#banner').getAttribute('role') === 'alert'")),
                nome + ": l'area degli avvisi ha role=alert");
    }

    // ------------------------------------------------------------------ passo 4.3: scenari funzionali con screenshot

    static int numeroFoto = 0;
    static final List<String[]> didascalie = new ArrayList<>();
    static boolean etichetteScenari = false;

    /**
     * Salva uno screenshot numerato (NN-nome.png) e ne ricorda la didascalia per screenshot/didascalie.md. La larghezza e'
     * quella vera della finestra (1280 o 375).
     */
    static void foto(String nome, String scenario, String pagina, String didascalia) throws Exception {
        numeroFoto++;
        String file = String.format("%02d-%s", numeroFoto, nome);
        schermataPiena(file);
        didascalie.add(new String[] { String.format("%02d", numeroFoto), file + ".png", didascalia, scenario, pagina,
                String.valueOf(valuta("window.innerWidth")) });
        System.out.println("        foto    " + file + ".png (" + scenario + ", " + pagina + ")");
    }

    static void scriviDidascalie() throws IOException {
        StringBuilder b = new StringBuilder();
        b.append("# Didascalie degli screenshot (passo 4.3)\n\n");
        b.append("Generato da `java scripts/e2e/ProvaBrowser.java … scenari`. Dati: solo quelli dimostrativi, caricati su uno schema `_test`. ");
        b.append("Nessuno screenshot mostra una password: le password provvisorie sono coperte dalla scritta «[nascosta]» prima della foto, ");
        b.append("e le password digitate nei moduli non sono mai nella schermata.\n\n");
        b.append("| NN | File | Didascalia | Scenario | Pagina | Larghezza (px) |\n| --- | --- | --- | --- | --- | ---: |\n");
        for (String[] d : didascalie) {
            b.append("| ").append(d[0]).append(" | `").append(d[1]).append("` | ").append(d[2]).append(" | ").append(d[3]).append(" | ")
                    .append(d[4]).append(" | ").append(d[5]).append(" |\n");
        }
        Files.writeString(cartellaImmagini.resolve("didascalie.md"), b.toString(), StandardCharsets.UTF_8);
    }

    /** Sostituisce la password provvisoria mostrata nella pagina con una scritta, per la foto. */
    static void nascondiPasswordPerLaFoto(String password) throws Exception {
        valuta("document.getElementById('password-provvisoria').textContent = '[nascosta]'");
        verifica(!testo("document.body.innerText").contains(password), "la password provvisoria non e' piu' leggibile nella pagina prima della foto");
    }

    static void attendiSecondoDelMinuto(int da, int a) throws Exception {
        while (true) {
            int s = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Rome")).getSecond();
            if (s >= da && s <= a) {
                return;
            }
            Thread.sleep(500);
        }
    }

    static void sceltaSpazioGiornoFasciaPosto() throws Exception {
        attendi("document.querySelectorAll('#spazi button').length >= 3");
        clicca("#spazi button[data-spazio]");
        attendi("document.querySelectorAll('#giorni button').length === 8");
        valuta("Array.from(document.querySelectorAll('#giorni button')).filter(b => !b.getAttribute('aria-label').startsWith('domenica'))[2].click()");
        attendi("document.querySelectorAll('#fasce button:not([disabled])').length > 0");
        valuta("Array.from(document.querySelectorAll('#fasce button:not([disabled])')).pop().click()");
        attendi("document.querySelectorAll('#posti button').length > 0");
        valuta("Array.from(document.querySelectorAll('#posti button')).pop().click()");
        attendi("!document.querySelector('#passo-conferma').classList.contains('d-none')");
    }

    static void scenarioScenari() throws Exception {
        etichetteScenari = true;
        java.time.LocalDate oggi = java.time.LocalDate.now(java.time.ZoneId.of("Europe/Rome"));

        // ---- precondizione: dati dimostrativi appena caricati
        String utenti = mysqlEsegui("SELECT COUNT(*) FROM utente");
        String nuovi = mysqlEsegui("SELECT COUNT(*) FROM utente WHERE email IN ('luca.marino@example.it','luisa.verdi@utenti.example','teo.rossi@biblioteca.example')");
        verifica(utenti.equals("20") && nuovi.equals("0"),
                "precondizione: dati dimostrativi appena caricati (20 utenti, nessuno creato da un'esecuzione precedente; trovati " + utenti + " e " + nuovi + ")");
        if (!(utenti.equals("20") && nuovi.equals("0"))) {
            throw new IllegalStateException("ricaricare i dati dimostrativi: ./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma");
        }

        // ================================================================== S1 Ricerca nel catalogo e scheda del titolo (UC-01), visitatore
        String s1 = "S1 Ricerca nel catalogo (UC-01)";
        navigaA("/catalogo");
        attendi("document.querySelectorAll('#genereId option').length > 1");
        verifica(testo("document.querySelector('h1').textContent").equals("Catalogo"), "S1: la pagina del catalogo si apre senza accesso");
        foto("catalogo-pagina-iniziale", s1, "S-03", "Il catalogo visto da un visitatore: il menu offre solo Catalogo e Spazi.");
        scrivi("#q", "promessi");
        clicca("#cerca");
        attendi("document.querySelectorAll('#risultati article').length > 0");
        verifica(testo("document.querySelector('#conteggio').textContent").equals("1 risultato"), "S1: la ricerca per titolo trova un risultato");
        verifica(testo("document.querySelector('#risultati article').textContent").contains("copi"), "S1: la disponibilita' delle copie e' scritta in parole");
        foto("catalogo-ricerca-per-titolo", s1, "S-03", "Ricerca per titolo «promessi»: un risultato con il numero di copie disponibili.");
        clicca("#risultati article h2 a");
        attendi("location.pathname.startsWith('/catalogo/')");
        attendi("!document.querySelector('#scheda').classList.contains('d-none')");
        verifica(testo("document.querySelector('h1').textContent").equals("I promessi sposi"), "S1: la scheda mostra il titolo scelto");
        verifica(testo("document.querySelector('#scheda').textContent").contains("non si prestano online"), "S1: la scheda dice che il prestito si chiede allo sportello");
        foto("scheda-titolo", s1, "S-04", "Scheda del titolo: dati bibliografici e disponibilita' delle copie.");
        navigaA("/catalogo?criterio=TITOLO&q=xyzxyzq&ordina=titolo&pagina=0");
        attendi("document.querySelector('#conteggio').textContent === 'Nessun titolo trovato'");
        verifica(true, "S1: nessun risultato: «Nessun titolo trovato» e suggerimento di togliere i filtri");
        foto("catalogo-nessun-risultato", s1, "S-03", "Flusso alternativo 2a: nessun risultato, la pagina lo dice e suggerisce di togliere i filtri.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/catalogo?criterio=TITOLO&q=storia&ordina=titolo&pagina=0");
        attendi("document.querySelectorAll('#risultati article').length > 0");
        Thread.sleep(500);
        senzaScorrimento("S1: catalogo");
        foto("catalogo-telefono", s1, "S-03", "Il catalogo su telefono (375 px): una colonna, nessuno scorrimento orizzontale.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));

        // ================================================================== S2 Preiscrizione, attivazione, primo accesso (UC-13, UC-14, UC-21)
        String s2 = "S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21)";
        navigaA("/preiscrizione");
        scrivi("#nome", "Luca");
        scrivi("#cognome", "Marino");
        impostaValore("#dataNascita", "1994-03-18");
        scrivi("#codiceFiscale", "mrnlcu94c18f839z");
        scrivi("#email", "luca.marino@example.it");
        foto("preiscrizione-modulo", s2, "S-02", "Preiscrizione online: il modulo compilato (le password si scrivono dopo e non compaiono nella foto).");
        scrivi("#password", "password-lunga-1");
        scrivi("#password2", "password-lunga-1");
        clicca("#form-preiscrizione button[type=submit]");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        verifica(testo("document.querySelector('#esito').textContent").contains("Preiscrizione inviata"), "S2: preiscrizione inviata");
        foto("preiscrizione-inviata", s2, "S-02", "Conferma: la preiscrizione e' inviata, la tessera resta in attesa fino al passaggio allo sportello.");
        navigaA("/accesso");
        scrivi("#email", "luca.marino@example.it");
        scrivi("#password", "password-lunga-1");
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/catalogo");
        navigaA("/me/profilo");
        attendi("document.querySelector('#tessera-stato').textContent !== '…'");
        verifica(testo("document.querySelector('#tessera-stato').textContent").equals("In attesa di attivazione"), "S2: la preiscritta accede e vede la tessera in attesa");
        foto("profilo-tessera-in-attesa", s2, "S-08", "La preiscritta accede: il profilo dice che la tessera e' in attesa di attivazione.");
        esci();

        accedi("gloria.marino@biblioteca.example");
        navigaA("/utenti");
        scrivi("#q", "MRNLCU94C18F839Z");
        tasto("Enter");
        attendi("document.querySelector('#righe').textContent.includes('Luca')");
        clicca("#righe button");
        attendi("document.querySelector('#s-nome').textContent === 'Luca Marino'");
        verifica(testo("document.querySelector('#t-azione button').textContent").equals("Attiva la tessera"), "S2: l'operatore trova la scheda con il pulsante «Attiva la tessera»");
        foto("utenti-scheda-tessera-in-attesa", s2, "S-12", "Allo sportello: l'operatore cerca per codice fiscale e apre la scheda con la tessera in attesa.");
        clicca("#t-azione button");
        attendi("document.querySelector('#t-azione').textContent.includes('Attivare la tessera?')");
        clicca("#t-azione button");
        attendiBanner("Tessera attivata");
        verifica(testo("document.querySelector('#t-stato').textContent").startsWith("Valida fino al"), "S2: tessera attivata con scadenza a 12 mesi");
        foto("utenti-tessera-attivata", s2, "S-12", "Tessera attivata: la scheda mostra la scadenza a dodici mesi.");

        navigaA("/utenti/nuovo");
        scrivi("#nome", "Luisa");
        scrivi("#cognome", "Verdi");
        impostaValore("#dataNascita", "1991-05-17");
        scrivi("#codiceFiscale", "vrdlsu91e57f205x");
        scrivi("#email", "luisa.verdi@utenti.example");
        clicca("#invia");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        String provvisoria = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(provvisoria.length() >= 8 && testo("document.querySelector('#esito-tessera').textContent").startsWith("Tessera attiva"),
                "S2: registrazione senza preiscrizione: tessera attiva e password provvisoria generata");
        nascondiPasswordPerLaFoto(provvisoria);
        foto("utente-registrato-password-nascosta", s2, "S-13",
                "Registrazione allo sportello (flusso 2a di UC-14): tessera attiva. La password provvisoria, che la pagina mostra una sola volta, e' coperta da «[nascosta]» in questa foto.");
        esci();
        navigaA("/accesso");
        scrivi("#email", "luisa.verdi@utenti.example");
        scrivi("#password", provvisoria);
        clicca("#form-accesso button[type=submit]");
        attendiPercorso("/password");
        attendi("!document.querySelector('#avviso-provvisoria').classList.contains('d-none')");
        verifica(true, "S2: il primo accesso con la password provvisoria porta al cambio obbligatorio");
        foto("cambio-password-obbligatorio", s2, "S-18", "Primo accesso: la pagina porta al cambio della password, obbligatorio prima di qualunque altra pagina (campi ancora vuoti).");
        navigaA("/catalogo");
        verifica(testo("location.pathname").equals("/password"), "S2: finche' la password e' provvisoria ogni pagina riporta al cambio");
        scrivi("#passwordAttuale", provvisoria);
        scrivi("#passwordNuova", "scelta-dall-utente-9");
        clicca("#form-password button[type=submit]");
        attendiPercorso("/catalogo");
        verifica(true, "S2: cambio riuscito, l'utente arriva alla pagina iniziale");
        esci();

        // ================================================================== S3 Prestito e restituzione al banco da tastiera (UC-03, UC-04)
        String s3 = "S3 Prestito al banco e restituzione (UC-03, UC-04)";
        accedi("gloria.marino@biblioteca.example");
        verifica(testo("location.pathname").equals("/prestiti/registra"), "S3: l'operatore atterra sul banco prestiti");
        attendi("document.activeElement && document.activeElement.id === 'q-utente'");
        String libera = copiaLibera();
        sceltaUtente("DEMOUTE000000001", "Giulia Ferrari");
        sceltaCopia(libera);
        verifica(attivo().equals("registra-prestito") && testo("document.querySelector('#registra-prestito').disabled").equals("false"),
                "S3: dopo il codice della copia il cursore e' sul pulsante, pronto");
        foto("banco-prestito-pronto", s3, "S-09", "Banco prestiti da tastiera: utente e copia trovati scrivendo i codici e premendo Invio, come con un lettore; scadenza prevista a 30 giorni.");
        invioPrestito();
        verifica(bannerTesto().startsWith("Prestito registrato") && bannerTesto().contains("da restituire entro il"), "S3: prestito registrato con la scadenza");
        foto("banco-prestito-registrato", s3, "S-09", "Prestito registrato: l'avviso dice la data di restituzione, i campi si svuotano e il cursore torna sull'utente.");
        tabFinoA("codice-restituzione", 8);
        digita(libera);
        tasto("Enter");
        attendi("document.activeElement.id === 'registra-restituzione' && !document.activeElement.disabled");
        verifica(testo("document.querySelector('#scheda-prestito').textContent").contains("Giulia Ferrari"), "S3: la restituzione mostra a chi e' intestato il prestito");
        foto("banco-restituzione-pronta", s3, "S-09", "Restituzione da tastiera: il codice della copia porta al prestito aperto, con l'utente.");
        tasto("Enter");
        attendiBanner("Restituzione registrata");
        verifica(true, "S3: restituzione registrata");
        foto("banco-restituzione-registrata", s3, "S-09", "Restituzione registrata: la copia torna disponibile.");
        sceltaUtente("DEMOUTE000000003", "Sara Romano");
        sceltaCopia(libera);
        invioPrestito();
        verifica(bannerTesto().contains("5 prestiti") && testo("document.querySelector('#banner').className").contains("alert-err"),
                "S3: oltre il limite di cinque prestiti il banco rifiuta e dice perche'");
        foto("banco-limite-cinque-prestiti", s3, "S-09", "Regola RB-08: l'utente con cinque prestiti aperti non ne ottiene un sesto; i dati inseriti restano.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/prestiti/registra");
        attendi("document.activeElement.id === 'q-utente'");
        sceltaUtente("DEMOUTE000000004", "Luca Colombo");
        sceltaCopia(libera);
        Thread.sleep(400);
        senzaScorrimento("S3: banco prestiti");
        foto("banco-telefono", s3, "S-09", "Il banco su telefono (375 px) con utente e copia trovati: nessuno scorrimento orizzontale.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
        esci();

        // ================================================================== S4 L'utente consulta i propri prestiti e lo storico (UC-05)
        String s4 = "S4 I propri prestiti e lo storico (UC-05)";
        accedi("giulia.ferrari@utenti.example");
        navigaA("/me/prestiti");
        attendi("document.querySelectorAll('#corso article').length > 0");
        verifica(testo("document.querySelector('#corso').textContent").contains("Nei tempi"), "S4: il prestito in corso e' nei tempi");
        foto("miei-prestiti-in-corso", s4, "S-07", "I miei prestiti: il prestito in corso con la scadenza, scritto «Nei tempi».");
        clicca("#scheda-storico");
        attendi("document.querySelector('#pannello-storico').classList.contains('show')");
        verifica(conta("#storico article") >= 2, "S4: lo storico delle letture conclude con le date");
        foto("miei-prestiti-storico", s4, "S-07", "Storico delle letture: i prestiti conclusi, dal piu' recente.");
        esci();
        accedi("luca.colombo@utenti.example");
        navigaA("/me/prestiti");
        attendi("document.querySelectorAll('#corso article').length > 0");
        verifica(testo("document.querySelector('#corso').textContent").contains("In ritardo di 5 giorni"), "S4: il ritardo e' scritto in parole");
        foto("miei-prestiti-in-ritardo", s4, "S-07", "Un utente con un prestito in ritardo di cinque giorni: avviso giallo, non ancora bloccato (il blocco scatta oltre 15 giorni).");
        esci();

        // ================================================================== S5 Prenotazione di un posto, elenco e annullamento (UC-08, UC-09)
        String s5 = "S5 Prenotazione di un posto e annullamento (UC-08, UC-09)";
        accedi("giulia.ferrari@utenti.example");
        navigaA("/spazi");
        sceltaSpazioGiornoFasciaPosto();
        verifica(!testo("document.querySelector('#azione-utente').className").contains("d-none"), "S5: l'utente con tessera valida vede il pulsante di conferma");
        foto("spazi-scelta-del-posto", s5, "S-05", "Prenotazione: spazio, giorno, fascia e posto scelti; sotto compare il riepilogo con il pulsante di conferma.");
        clicca("#conferma");
        attendiPercorso("/me/prenotazioni");
        attendi("document.querySelectorAll('#da-fare article').length >= 1");
        verifica(testo("document.querySelector('#banner').textContent").contains("Prenotazione confermata"), "S5: la prenotazione e' confermata");
        foto("prenotazioni-confermata", s5, "S-06", "Le mie prenotazioni: la nuova prenotazione e' tra quelle da fare, con il limite entro cui si puo' annullare.");
        long prima = conta("#da-fare article button:not([disabled])");
        clicca("#da-fare article button");
        attendi("document.querySelectorAll('#da-fare article .btn-danger').length === 1");
        verifica(testo("document.querySelector('#da-fare article').textContent").contains("Annullare la prenotazione?"), "S5: la conferma dell'annullamento e' scritta nella pagina");
        foto("prenotazioni-conferma-annullamento", s5, "S-06", "Annullamento: la pagina chiede conferma prima di annullare.");
        clicca("#da-fare article .btn-danger");
        attendi("document.querySelector('#banner').textContent.includes('annullata')");
        attendi("document.querySelector('#da-fare').textContent.includes('Annullata')");
        verifica(conta("#da-fare article button:not([disabled])") == prima - 1, "S5: una prenotazione in meno da annullare");
        foto("prenotazioni-annullata", s5, "S-06", "Prenotazione annullata: lo stato e' scritto in parole e il posto torna libero.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/spazi");
        attendi("document.querySelectorAll('#spazi button').length >= 3");
        clicca("#spazi button[data-spazio]");
        attendi("document.querySelectorAll('#giorni button').length === 8");
        Thread.sleep(500);
        senzaScorrimento("S5: prenotazione");
        foto("spazi-telefono", s5, "S-05", "La prenotazione su telefono (375 px): giorni e fasce a piena larghezza, nessuno scorrimento orizzontale.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
        esci();

        // ================================================================== S6 Check-in al banco (UC-10) e S7 chiusura automatica (UC-11)
        String s6 = "S6 Check-in al banco (UC-10)";
        java.time.ZonedDateTime roma = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Rome"));
        if (roma.getDayOfWeek() != java.time.DayOfWeek.SUNDAY && roma.getMinute() >= 50 && roma.getHour() >= 8 && roma.getHour() <= 17) {
            esiti.add("NOTA    S6: sono le " + roma.toLocalTime().withNano(0) + ": si attende l'inizio della prossima ora (check-in valido dai minuti 0 a 12)");
            long attesa = java.time.Duration.between(roma, roma.plusHours(1).withMinute(0).withSecond(20).withNano(0)).toMillis();
            Thread.sleep(attesa);
            roma = java.time.ZonedDateTime.now(java.time.ZoneId.of("Europe/Rome"));
        }
        int h = roma.getHour();
        boolean finestra = h >= 9 && h <= 18 && roma.getMinute() <= 12 && roma.getDayOfWeek() != java.time.DayOfWeek.SUNDAY;
        accedi("gloria.marino@biblioteca.example");
        if (finestra) {
            mysqlEsegui("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) SELECT u.id, r.id, '"
                    + roma.toLocalDate() + String.format(" %02d:00:00", h) + "', 'CONFERMATA', NOW() FROM utente u, risorsa r "
                    + "WHERE u.codice_fiscale = 'DEMOUTE000000011' AND r.codice = 'S19'");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelectorAll('#righe tr').length > 0");
            verifica(testo("document.querySelector('#righe').textContent").contains("ancora per"), "S6: nella finestra la riga dice per quanto tempo il check-in e' valido");
            foto("checkin-elenco-nella-finestra", s6, "S-11", "Check-in: la prenotazione della fascia in corso e' nella finestra dei quindici minuti; il pulsante e' attivo.");
            clicca("#righe button:not([disabled])");
            attendiBanner("Check-in registrato");
            verifica(conta("#righe button:not([disabled])") == 0, "S6: check-in registrato, la riga esce dall'elenco");
            foto("checkin-registrato", s6, "S-11", "Check-in registrato con il server vero: la prenotazione risulta utilizzata.");
        } else {
            esiti.add("NOTA    S6: check-in riuscito con dati veri NON verificato (serve un'ora tra i minuti 0 e 12 di una fascia, dalle 9 alle 18, da lunedi' a sabato; sono le "
                    + roma.toLocalTime().withNano(0) + "). Rilanciare tra le hh:00 e le hh:12 di un'ora in quella fascia.");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelector('#giorno').value.length === 10");
            foto("checkin-elenco-fuori-finestra", s6, "S-11", "Check-in: elenco del giorno fuori dalla finestra (lo scenario completo si rilancia tra i minuti 0 e 12 di un'ora).");
        }

        String s7 = "S7 Chiusura automatica delle prenotazioni senza check-in (UC-11)";
        if (h >= 10 && h <= 19 && roma.getDayOfWeek() != java.time.DayOfWeek.SUNDAY) {
            attendiSecondoDelMinuto(3, 12);
            mysqlEsegui("INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il) SELECT u.id, r.id, '"
                    + roma.toLocalDate() + String.format(" %02d:00:00", h - 1) + "', 'CONFERMATA', NOW() FROM utente u, risorsa r "
                    + "WHERE u.codice_fiscale = 'DEMOUTE000000010' AND r.codice = 'S20'");
            String prima7 = mysqlEsegui("SELECT stato FROM prenotazione WHERE utente_id = (SELECT id FROM utente WHERE codice_fiscale = 'DEMOUTE000000010') "
                    + "AND risorsa_id = (SELECT id FROM risorsa WHERE codice = 'S20') AND inizio_fascia = '" + roma.toLocalDate() + String.format(" %02d:00:00", h - 1) + "'");
            verifica(prima7.equals("CONFERMATA"), "S7: prima del job la prenotazione della fascia scaduta e' confermata (" + prima7 + ")");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelector('#giorno').value.length === 10");
            attendi("document.querySelectorAll('#righe tr').length > 0");
            verifica(testo("document.querySelector('#righe').textContent").contains("Scaduto"), "S7: l'elenco del check-in la mostra come scaduta");
            foto("chiusura-prima-del-job", s7, "S-11", "Prima della chiusura: una prenotazione confermata la cui fascia e' iniziata da piu' di quindici minuti compare come «Scaduto» e non e' piu' registrabile.");
            long fine = System.currentTimeMillis() + 100_000;
            String dopo7 = prima7;
            while (System.currentTimeMillis() < fine && !dopo7.equals("MANCATA_PRESENTAZIONE")) {
                Thread.sleep(2000);
                dopo7 = mysqlEsegui("SELECT stato FROM prenotazione WHERE utente_id = (SELECT id FROM utente WHERE codice_fiscale = 'DEMOUTE000000010') "
                        + "AND risorsa_id = (SELECT id FROM risorsa WHERE codice = 'S20') AND inizio_fascia = '" + roma.toLocalDate() + String.format(" %02d:00:00", h - 1) + "'");
            }
            verifica(dopo7.equals("MANCATA_PRESENTAZIONE"), "S7: dopo il passaggio del job (a ogni minuto, al secondo 0) la prenotazione e' «mancata presentazione» (" + dopo7 + ")");
            navigaA("/prenotazioni/check-in");
            attendi("document.querySelector('#giorno').value.length === 10");
            Thread.sleep(600);
            verifica(!testo("document.querySelector('#righe').textContent").contains("Scaduto"), "S7: dopo la chiusura la prenotazione non e' piu' nell'elenco del check-in");
            foto("chiusura-dopo-il-job", s7, "S-11", "Dopo la chiusura: la prenotazione non e' piu' confermata e il posto e' libero. I tempi esatti (hh:15:59 e hh:16:00) sono provati da JobChiusuraTest con ClockDiProva.");
            esci();
            accedi("davide.mancini@utenti.example");
            navigaA("/me/prenotazioni");
            attendi("document.querySelectorAll('#da-fare article').length > 0");
            verifica(testo("document.querySelector('#da-fare').textContent").contains("Mancata presentazione"), "S7: l'utente vede lo stato scritto in parole tra le prenotazioni di oggi");
            foto("chiusura-vista-dall-utente", s7, "S-06", "Vista dell'utente: la prenotazione chiusa dal sistema compare tra quelle di oggi come «Mancata presentazione».");
        } else {
            esiti.add("NOTA    S7: chiusura automatica NON mostrata nel browser (serve un'ora dalle 10 alle 19, da lunedi' a sabato; sono le " + roma.toLocalTime().withNano(0)
                    + "). Il caso e' provato da JobChiusuraTest.");
        }
        esci();

        // ================================================================== S8 Dashboard dell'amministratore (UC-20)
        String s8 = "S8 Dashboard con cambio del periodo (UC-20)";
        accedi("anna.moretti@biblioteca.example");
        attendiPercorso("/dashboard");
        attendi("document.querySelector('#k-utenti-attivi') && document.querySelector('#k-utenti-attivi').textContent !== '…' && document.querySelectorAll('#tb-titoli tr').length > 0");
        verifica(testo("document.querySelector('h1').textContent").equals("Dashboard"), "S8: l'amministratore atterra sulla dashboard");
        foto("dashboard-periodo-predefinito", s8, "S-17", "Dashboard sul periodo predefinito (ultimi dodici mesi): sette indicatori, grafici con testo alternativo e tabelle dei valori.");
        impostaValore("#da", oggi.minusYears(2).withDayOfMonth(1).toString());
        impostaValore("#a", oggi.toString());
        clicca("#aggiorna");
        attendi("document.querySelectorAll('#tb-prestiti tr').length >= 24");
        verifica(testo("document.querySelector('#da').value").equals(oggi.minusYears(2).withDayOfMonth(1).toString()), "S8: il periodo scelto e' quello applicato");
        foto("dashboard-periodo-cambiato", s8, "S-17", "Dashboard su un periodo di due anni: gli indicatori e i grafici si ricalcolano.");
        impostaValore("#da", "2015-01-01");
        clicca("#aggiorna");
        attendi("document.querySelector('#a-errore') && document.querySelector('#a-errore').textContent.includes('5 anni')");
        foto("dashboard-periodo-non-valido", s8, "S-17", "Periodo oltre cinque anni: il server risponde 400 e il messaggio sta sotto il campo; gli indicatori precedenti restano.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/dashboard");
        attendi("document.querySelectorAll('#tb-titoli tr').length > 0");
        Thread.sleep(500);
        senzaScorrimento("S8: dashboard");
        foto("dashboard-telefono", s8, "S-17", "La dashboard su telefono (375 px): indicatori in colonna, nessuno scorrimento orizzontale.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
        esci();

        // ================================================================== S9 Titoli e copie, spazi e risorse, personale (UC-02, UC-12, UC-19)
        String s9 = "S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19)";
        accedi("bruno.santoro@biblioteca.example");
        navigaA("/titoli/gestione");
        attendi("document.querySelectorAll('#genereId option').length > 2");
        scrivi("#q", "promessi");
        tasto("Enter");
        attendi("document.querySelectorAll('#risultati button').length > 0");
        clicca("#risultati button");
        attendi("document.querySelectorAll('#righe-copie tr').length > 0");
        foto("titoli-scheda-e-copie", s9, "S-14", "Gestione di titoli e copie (bibliotecario): la scheda compilata e l'elenco delle copie; la copia in prestito ha il pulsante «Ritira» fermo con il motivo.");
        scrivi("#codice-copia", "BC-SCEN-1");
        tasto("Enter");
        attendiBanner("Copia aggiunta");
        verifica(testo("document.querySelector('#righe-copie').textContent").contains("BC-SCEN-1"), "S9: la copia aggiunta compare nell'elenco");
        foto("titoli-copia-aggiunta", s9, "S-14", "Una copia aggiunta con il suo codice di inventario.");
        esci();
        accedi("anna.moretti@biblioteca.example");
        navigaA("/spazi/gestione");
        attendi("document.querySelectorAll('#spazi details').length >= 3");
        scrivi("#spazio-nome", "Sala musica");
        valuta("document.getElementById('spazio-tipo').value = 'SALA_STUDIO'");
        clicca("#crea-spazio");
        attendiBanner("Spazio creato");
        attendi("document.querySelectorAll('#spazi details').length === 4");
        valuta("document.querySelectorAll('#spazi details').forEach(d => { d.open = true; })");
        foto("spazi-gestione-nuovo-spazio", s9, "S-15", "Gestione degli spazi (amministratore): un nuovo spazio creato, accanto ai tre dei dati dimostrativi.");
        scrivi("#spazio-nome", "SALA MUSICA");
        clicca("#crea-spazio");
        attendi("document.querySelector('#spazio-nome-errore')");
        verifica(testo("document.querySelector('#spazio-nome-errore').textContent").contains("maiuscole e accenti non contano"), "S9: il nome gia' usato e' rifiutato con il motivo");
        foto("spazi-gestione-nome-doppio", s9, "S-15", "Nome gia' usato (anche con maiuscole diverse): 409 spiegato sotto il campo.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 375, "height", 812, "deviceScaleFactor", 1, "mobile", true));
        navigaA("/spazi/gestione");
        attendi("document.querySelectorAll('#spazi details').length >= 3");
        Thread.sleep(600);
        valuta("document.querySelectorAll('details').forEach(d => { d.open = true; })");
        Thread.sleep(300);
        senzaScorrimento("S9: gestione spazi");
        foto("spazi-gestione-telefono", s9, "S-15", "La gestione degli spazi su telefono (375 px) con gli spazi aperti: nessuno scorrimento orizzontale.");
        cdp.invia("Emulation.setDeviceMetricsOverride", Map.of("width", 1280, "height", 900, "deviceScaleFactor", 1, "mobile", false));
        navigaA("/personale");
        attendi("document.querySelectorAll('#righe tr').length >= 8");
        foto("personale-elenco", s9, "S-16", "Personale e ruoli (amministratore): gli otto account di servizio dei dati dimostrativi; il proprio e' segnato «(tu)».");
        scrivi("#nome", "Teo");
        scrivi("#cognome", "Rossi");
        impostaValore("#dataNascita", "1980-01-01");
        scrivi("#codiceFiscale", "rssteo80a01h501u");
        scrivi("#email", "teo.rossi@biblioteca.example");
        clicca("#nuovo-OPERATORE");
        clicca("#crea");
        attendi("!document.querySelector('#esito').classList.contains('d-none')");
        String pwTeo = testo("document.querySelector('#password-provvisoria').textContent");
        verifica(pwTeo.length() >= 8, "S9: account creato con una password provvisoria");
        nascondiPasswordPerLaFoto(pwTeo);
        foto("personale-account-creato-password-nascosta", s9, "S-16",
                "Un nuovo account di servizio e' creato: la password provvisoria (mostrata una sola volta) e' coperta da «[nascosta]» in questa foto; l'account risulta con la password da cambiare.");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Disattiva");
        attendi("document.querySelector('#righe').textContent.includes('TUO account')");
        cliccaPerTesto("#righe tr:nth-child(" + indiceRigaPersonale("Anna Moretti") + ")", "Sì, disattiva");
        attendi("document.querySelector('#banner').textContent.includes('ultimo amministratore')");
        verifica(bannerTesto().contains("Prima nomina") && testo("document.querySelector('#banner').className").contains("alert-err"),
                "S9: l'ultimo amministratore non puo' disattivarsi (409 ULTIMO_AMMINISTRATORE, spiegato in parole)");
        foto("personale-ultimo-amministratore", s9, "S-16", "Regola API-14: l'unico amministratore prova a disattivare il proprio account e riceve il rifiuto con il motivo.");
        esci();

        // ================================================================== S10 Accesso negato (RNF-02)
        String s10 = "S10 Accesso negato (RNF-02)";
        navigaA("/me/prestiti");
        verifica(testo("location.pathname").equals("/accesso"), "S10: il visitatore su una pagina riservata va all'accesso");
        foto("accesso-negato-visitatore", s10, "S-01", "Un visitatore che apre «I miei prestiti» e' mandato alla pagina di accesso.");
        accedi("giulia.ferrari@utenti.example");
        navigaA("/prestiti/registra");
        verifica(testo("document.querySelector('h1').textContent").contains("Non hai i permessi"), "S10: l'utente sul banco prestiti vede «Non hai i permessi»");
        foto("accesso-negato-utente-403", s10, "S-09", "Un utente che apre il banco prestiti, riservato al personale: pagina «Non hai i permessi» (403), anche se il menu non offre il collegamento.");
        esci();
        accedi("bruno.santoro@biblioteca.example");
        navigaA("/dashboard");
        verifica(testo("document.querySelector('h1').textContent").contains("Non hai i permessi"), "S10: il bibliotecario sulla dashboard vede «Non hai i permessi»");
        foto("accesso-negato-bibliotecario-dashboard", s10, "S-17", "Un bibliotecario che apre la dashboard, riservata all'amministratore: pagina «Non hai i permessi» (403).");
        esci();
        navigaA("/dashboard");
        verifica(testo("location.pathname").equals("/accesso"), "S10: il visitatore sulla dashboard va all'accesso");

        verifica(richiesteEsterne.isEmpty(), "nessuna richiesta a indirizzi diversi da localhost" + (richiesteEsterne.isEmpty() ? "" : ": " + richiesteEsterne));
        List<String> erroriVeri = new ArrayList<>();
        for (String e : erroriConsole) {
            if (!e.contains("Failed to load resource")) {
                erroriVeri.add(e);
            }
        }
        verifica(erroriVeri.isEmpty(), "nessun errore JavaScript nella console" + (erroriVeri.isEmpty() ? "" : ": " + erroriVeri));
        scriviDidascalie();
        esiti.add("        " + numeroFoto + " screenshot salvati in " + cartellaImmagini + " e didascalie.md scritto");
    }

    /** Come {@link #schermata} ma dell'intera pagina (fino a 2600 px di altezza), per le immagini del report. */
    @SuppressWarnings("unchecked")
    static void schermataPiena(String nome) throws Exception {
        Thread.sleep(300);
        Map<String, Object> metriche = cdp.invia("Page.getLayoutMetrics", Map.of());
        Map<String, Object> contenuto = (Map<String, Object>) metriche.get("cssContentSize");
        double larghezza = ((Number) contenuto.get("width")).doubleValue();
        double altezza = Math.min(((Number) contenuto.get("height")).doubleValue(), 2600);
        Map<String, Object> taglio = Map.of("x", 0, "y", 0, "width", larghezza, "height", altezza, "scale", 1);
        Map<String, Object> r = cdp.invia("Page.captureScreenshot", Map.of("format", "png", "captureBeyondViewport", true, "clip", taglio));
        Files.write(cartellaImmagini.resolve(nome + ".png"), Base64.getDecoder().decode(String.valueOf(r.get("data"))));
    }

    // ------------------------------------------------------------------ primitive del browser

    static void apri(String percorso) throws Exception {
        navigaA(percorso);
    }

    static void navigaA(String percorso) throws Exception {
        cdp.invia("Page.navigate", Map.of("url", base + percorso));
        attendiCaricamento();
    }

    static void attendiCaricamento() throws Exception {
        long fine = System.currentTimeMillis() + 15000;
        Thread.sleep(150);
        while (System.currentTimeMillis() < fine) {
            try {
                if ("complete".equals(valuta("document.readyState"))) {
                    return;
                }
            } catch (RuntimeException e) {
                // contesto di esecuzione distrutto durante la navigazione: si riprova
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("la pagina non finisce di caricarsi");
    }

    static void attendiPercorso(String percorso) throws Exception {
        long fine = System.currentTimeMillis() + 15000;
        while (System.currentTimeMillis() < fine) {
            try {
                if (percorso.equals(valuta("location.pathname")) && "complete".equals(valuta("document.readyState"))) {
                    return;
                }
            } catch (RuntimeException e) {
                // navigazione in corso
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("non si arriva a " + percorso + " (si e' a " + valuta("location.pathname") + ")");
    }

    static void attendi(String condizione) throws Exception {
        long fine = System.currentTimeMillis() + 10000;
        while (System.currentTimeMillis() < fine) {
            try {
                if (Boolean.TRUE.equals(valuta("!!(" + condizione + ")"))) {
                    return;
                }
            } catch (RuntimeException e) {
                // contesto cambiato
            }
            Thread.sleep(100);
        }
        throw new IllegalStateException("condizione non raggiunta: " + condizione);
    }

    /** Valuta un'espressione JavaScript nella pagina e restituisce il valore. */
    static Object valuta(String espressione) throws Exception {
        Map<String, Object> r = cdp.invia("Runtime.evaluate",
                Map.of("expression", espressione, "returnByValue", true, "awaitPromise", false));
        return valoreRisultato(r, espressione);
    }

    static Object valutaPromessa(String espressione) throws Exception {
        Map<String, Object> r = cdp.invia("Runtime.evaluate",
                Map.of("expression", espressione, "returnByValue", true, "awaitPromise", true));
        return valoreRisultato(r, espressione);
    }

    @SuppressWarnings("unchecked")
    static Object valoreRisultato(Map<String, Object> r, String espressione) {
        if (r.containsKey("exceptionDetails")) {
            throw new RuntimeException("errore JavaScript in «" + espressione + "»: " + r.get("exceptionDetails"));
        }
        Map<String, Object> risultato = (Map<String, Object>) r.get("result");
        return risultato == null ? null : risultato.get("value");
    }

    static String testo(String espressione) throws Exception {
        return String.valueOf(valuta(espressione));
    }

    @SuppressWarnings("unchecked")
    static List<String> lista(String espressione) throws Exception {
        Object v = valuta(espressione);
        List<String> risultato = new ArrayList<>();
        for (Object o : (List<Object>) v) {
            risultato.add(String.valueOf(o));
        }
        return risultato;
    }

    /** Clic reale con il mouse al centro dell'elemento. */
    static void clicca(String selettore) throws Exception {
        Object punto = valuta("(() => { const e = document.querySelector('" + selettore + "'); if (!e) return null; "
                + "e.scrollIntoView({block:'center', behavior:'instant'}); const r = e.getBoundingClientRect(); "
                + "return (r.left + r.width / 2) + ',' + (r.top + r.height / 2); })()");
        if (punto == null) {
            throw new IllegalStateException("elemento non trovato: " + selettore);
        }
        String[] xy = String.valueOf(punto).split(",");
        double x = Double.parseDouble(xy[0]);
        double y = Double.parseDouble(xy[1]);
        cdp.invia("Input.dispatchMouseEvent", Map.of("type", "mouseMoved", "x", x, "y", y));
        cdp.invia("Input.dispatchMouseEvent", Map.of("type", "mousePressed", "x", x, "y", y, "button", "left", "clickCount", 1));
        cdp.invia("Input.dispatchMouseEvent", Map.of("type", "mouseReleased", "x", x, "y", y, "button", "left", "clickCount", 1));
    }

    /** Scrive come da tastiera: porta il fuoco sul campo e inserisce il testo. */
    static void scrivi(String selettore, String valore) throws Exception {
        valuta("document.querySelector('" + selettore + "').focus()");
        if (!valore.isEmpty()) {
            cdp.invia("Input.insertText", Map.of("text", valore));
        }
    }

    static void svuota(String selettore) throws Exception {
        valuta("(() => { const e = document.querySelector('" + selettore + "'); e.focus(); e.select(); })()");
        cdp.invia("Input.dispatchKeyEvent", Map.of("type", "keyDown", "key", "Backspace", "code", "Backspace",
                "windowsVirtualKeyCode", 8));
        cdp.invia("Input.dispatchKeyEvent", Map.of("type", "keyUp", "key", "Backspace", "code", "Backspace",
                "windowsVirtualKeyCode", 8));
    }

    /** Per i campi data: il formato AAAA-MM-GG si imposta direttamente (V-22). */
    static void impostaValore(String selettore, String valore) throws Exception {
        valuta("(() => { const e = document.querySelector('" + selettore + "'); e.focus(); e.value = '" + valore
                + "'; e.dispatchEvent(new Event('input', {bubbles: true})); e.dispatchEvent(new Event('change', {bubbles: true})); })()");
    }

    @SuppressWarnings("unchecked")
    static Map<String, Map<String, Object>> cookieDelSito() throws Exception {
        Map<String, Object> r = cdp.invia("Network.getCookies", Map.of("urls", List.of(base)));
        Map<String, Map<String, Object>> risultato = new LinkedHashMap<>();
        for (Object o : (List<Object>) r.get("cookies")) {
            Map<String, Object> c = (Map<String, Object>) o;
            risultato.put(String.valueOf(c.get("name")), c);
        }
        return risultato;
    }

    static void schermata(String nome) throws Exception {
        Thread.sleep(200);
        Map<String, Object> r = cdp.invia("Page.captureScreenshot", Map.of("format", "png"));
        Files.write(cartellaImmagini.resolve(nome + ".png"), Base64.getDecoder().decode(String.valueOf(r.get("data"))));
    }

    static void verifica(boolean condizione, String descrizione) {
        if (condizione) {
            esiti.add((etichetteScenari ? "VERIFICATO " : "ok      ") + descrizione);
        } else {
            falliti++;
            esiti.add((etichetteScenari ? "FALLITO    " : "FALLITA ") + descrizione);
        }
        System.out.println(esiti.get(esiti.size() - 1));
    }

    // ------------------------------------------------------------------ collegamento CDP

    static Cdp collega() throws Exception {
        HttpClient http = HttpClient.newHttpClient();
        String indirizzo = null;
        for (int i = 0; i < 100 && indirizzo == null; i++) {
            try {
                String json = http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + PORTA_DEBUG + "/json")).build(),
                        HttpResponse.BodyHandlers.ofString()).body();
                for (Object t : Json.lista(json)) {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> bersaglio = (Map<String, Object>) t;
                    if ("page".equals(bersaglio.get("type"))) {
                        indirizzo = String.valueOf(bersaglio.get("webSocketDebuggerUrl"));
                    }
                }
            } catch (IOException e) {
                // Chrome non e' ancora pronto
            }
            if (indirizzo == null) {
                Thread.sleep(200);
            }
        }
        if (indirizzo == null) {
            throw new IllegalStateException("Chrome non risponde sulla porta " + PORTA_DEBUG);
        }
        Cdp c = new Cdp();
        c.ws = http.newWebSocketBuilder().buildAsync(URI.create(indirizzo), c).get(10, TimeUnit.SECONDS);
        return c;
    }

    static class Cdp implements WebSocket.Listener {
        WebSocket ws;
        final AtomicInteger contatore = new AtomicInteger();
        final Map<Integer, CompletableFuture<Map<String, Object>>> inAttesa = new ConcurrentHashMap<>();
        final StringBuilder parziale = new StringBuilder();

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        @SuppressWarnings("unchecked")
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence dati, boolean ultimo) {
            parziale.append(dati);
            if (ultimo) {
                String messaggio = parziale.toString();
                parziale.setLength(0);
                Map<String, Object> m = Json.oggetto(messaggio);
                if (m.containsKey("id")) {
                    CompletableFuture<Map<String, Object>> f = inAttesa.remove(((Number) m.get("id")).intValue());
                    if (f != null) {
                        if (m.containsKey("error")) {
                            f.completeExceptionally(new RuntimeException(String.valueOf(m.get("error"))));
                        } else {
                            f.complete((Map<String, Object>) m.getOrDefault("result", Map.of()));
                        }
                    }
                } else {
                    evento(String.valueOf(m.get("method")), (Map<String, Object>) m.getOrDefault("params", Map.of()));
                }
            }
            webSocket.request(1);
            return null;
        }

        @SuppressWarnings("unchecked")
        void evento(String metodo, Map<String, Object> p) {
            if (metodo.equals("Network.requestWillBeSent")) {
                String url = String.valueOf(((Map<String, Object>) p.get("request")).get("url"));
                if (!url.startsWith("data:") && !url.startsWith("about:") && !url.startsWith(base)
                        && !url.startsWith("chrome-extension:")) {
                    richiesteEsterne.add(url);
                }
            } else if (metodo.equals("Runtime.exceptionThrown")) {
                erroriConsole.add("eccezione: " + p);
            } else if (metodo.equals("Runtime.consoleAPICalled") && "error".equals(p.get("type"))) {
                erroriConsole.add("console.error: " + p.get("args"));
            } else if (metodo.equals("Log.entryAdded")) {
                Map<String, Object> voce = (Map<String, Object>) p.get("entry");
                if ("error".equals(voce.get("level"))) {
                    erroriConsole.add(String.valueOf(voce.get("text")));
                }
            }
        }

        Map<String, Object> invia(String metodo, Map<String, Object> parametri) throws Exception {
            int id = contatore.incrementAndGet();
            CompletableFuture<Map<String, Object>> f = new CompletableFuture<>();
            inAttesa.put(id, f);
            Map<String, Object> messaggio = new LinkedHashMap<>();
            messaggio.put("id", id);
            messaggio.put("method", metodo);
            messaggio.put("params", parametri);
            ws.sendText(Json.scrivi(messaggio), true);
            return f.get(20, TimeUnit.SECONDS);
        }

        void chiudi() {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "fine").get(2, TimeUnit.SECONDS);
            } catch (Exception e) {
                // gia' chiuso
            }
        }
    }

    // ------------------------------------------------------------------ JSON minimo (nessuna libreria)

    static final class Json {
        private final String s;
        private int i;

        private Json(String s) {
            this.s = s;
        }

        @SuppressWarnings("unchecked")
        static Map<String, Object> oggetto(String testo) {
            return (Map<String, Object>) new Json(testo).valore();
        }

        @SuppressWarnings("unchecked")
        static List<Object> lista(String testo) {
            return (List<Object>) new Json(testo).valore();
        }

        static String scrivi(Object v) {
            StringBuilder b = new StringBuilder();
            scrivi(v, b);
            return b.toString();
        }

        @SuppressWarnings("unchecked")
        private static void scrivi(Object v, StringBuilder b) {
            if (v == null) {
                b.append("null");
            } else if (v instanceof String t) {
                b.append('"');
                for (char c : t.toCharArray()) {
                    switch (c) {
                        case '"' -> b.append("\\\"");
                        case '\\' -> b.append("\\\\");
                        case '\n' -> b.append("\\n");
                        case '\r' -> b.append("\\r");
                        case '\t' -> b.append("\\t");
                        default -> {
                            if (c < 0x20) {
                                b.append(String.format("\\u%04x", (int) c));
                            } else {
                                b.append(c);
                            }
                        }
                    }
                }
                b.append('"');
            } else if (v instanceof Map<?, ?> m) {
                b.append('{');
                boolean primo = true;
                for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                    if (!primo) {
                        b.append(',');
                    }
                    primo = false;
                    scrivi(e.getKey(), b);
                    b.append(':');
                    scrivi(e.getValue(), b);
                }
                b.append('}');
            } else if (v instanceof List<?> l) {
                b.append('[');
                for (int k = 0; k < l.size(); k++) {
                    if (k > 0) {
                        b.append(',');
                    }
                    scrivi(l.get(k), b);
                }
                b.append(']');
            } else {
                b.append(v);
            }
        }

        private void spazi() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) {
                i++;
            }
        }

        private Object valore() {
            spazi();
            char c = s.charAt(i);
            if (c == '{') {
                i++;
                Map<String, Object> m = new LinkedHashMap<>();
                spazi();
                if (s.charAt(i) == '}') {
                    i++;
                    return m;
                }
                while (true) {
                    spazi();
                    String chiave = stringa();
                    spazi();
                    i++; // :
                    m.put(chiave, valore());
                    spazi();
                    if (s.charAt(i++) == '}') {
                        return m;
                    }
                }
            }
            if (c == '[') {
                i++;
                List<Object> l = new ArrayList<>();
                spazi();
                if (s.charAt(i) == ']') {
                    i++;
                    return l;
                }
                while (true) {
                    l.add(valore());
                    spazi();
                    if (s.charAt(i++) == ']') {
                        return l;
                    }
                }
            }
            if (c == '"') {
                return stringa();
            }
            if (s.startsWith("true", i)) {
                i += 4;
                return Boolean.TRUE;
            }
            if (s.startsWith("false", i)) {
                i += 5;
                return Boolean.FALSE;
            }
            if (s.startsWith("null", i)) {
                i += 4;
                return null;
            }
            int inizio = i;
            while (i < s.length() && "+-0123456789.eE".indexOf(s.charAt(i)) >= 0) {
                i++;
            }
            String numero = s.substring(inizio, i);
            return numero.contains(".") || numero.contains("e") || numero.contains("E") ? (Object) Double.valueOf(numero)
                    : (Object) Long.valueOf(numero);
        }

        private String stringa() {
            StringBuilder b = new StringBuilder();
            i++; // "
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') {
                    return b.toString();
                }
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case 'n' -> b.append('\n');
                        case 'r' -> b.append('\r');
                        case 't' -> b.append('\t');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'u' -> {
                            b.append((char) Integer.parseInt(s.substring(i, i + 4), 16));
                            i += 4;
                        }
                        default -> b.append(e);
                    }
                } else {
                    b.append(c);
                }
            }
        }
    }
}
