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
        verifica(testo("document.querySelector('h1').textContent").contains("Pagina non trovata"),
                "pagina iniziale dell'operatore non ancora realizzata: pagina 404 con il menu");
        attendi("document.querySelector('#sessione-nome') && document.querySelector('#sessione-nome').textContent.length > 0");
        verifica(testo("document.querySelector('#sessione-nome').textContent").equals("Gloria Marino"),
                "il menu mostra il nome dalla sessione (EP-04): " + testo("document.querySelector('#sessione-nome').textContent"));
        List<String> voci = lista("Array.from(document.querySelectorAll('#menu .navbar-nav a')).map(a => a.textContent.trim())");
        verifica(voci.equals(List.of("Catalogo", "Spazi", "Banco prestiti", "Prestiti in corso", "Check-in", "Utenti")),
                "menu dell'operatore: " + voci);
        verifica(testo("document.querySelector('#menu').textContent").contains("(Operatore)"), "il ruolo e' mostrato");
        schermata("operatore-pagina-404");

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
            esiti.add("ok      " + descrizione);
        } else {
            falliti++;
            esiti.add("FALLITA " + descrizione);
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
