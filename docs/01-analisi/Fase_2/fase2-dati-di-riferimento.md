# Fase 2 – Dati di riferimento

Valori e decisioni fissati nella progettazione (2.1–2.6), da mantenere coerenti in Fase 3 (implementazione), Fase 4 (test) e nel report.
Versioni dei capitoli: 2.1 → 4.5, 2.2 → 1.8, 2.3 → 1.9, 2.4 → 1.2, 2.5 → 1.1, 2.6 → 1.2. In caso di dubbio prevale il capitolo; le decisioni complete sono nel registro di §2.6.6.
Documento di lavoro: non fa parte del report. I valori della Fase 1 (regole numeriche, KPI, ruoli) sono in `fase1-dati-di-riferimento.md` e non si ripetono.

## Ambiente e tecnologie (2.1)

| Dato | Valore |
| --- | --- |
| Linguaggio e framework | Java 21, Spring Boot 4.1.x (Spring Security 7, Jackson 3), Maven, Git |
| Database | MySQL 8.x locale (lo script richiede 8.0.16 o successivo); schema creato da `schema.sql`, non da Hibernate (`ddl-auto=validate`, A-09) |
| Front-end | Pagine Thymeleaf come guscio, Bootstrap 5.3 e altre librerie come file locali (WebJars), JavaScript nativo con `fetch` (D-02, A-08) |
| Esecuzione | Installazione nativa; niente Docker né cloud (D-06); si avvia con le sole istruzioni del README (RNF-08) |
| Pacchetto base | `it.biblioteca`; moduli `catalogo`, `tesseramento`, `prestiti`, `prenotazioni`, `reportistica`, `sicurezza`, `comune` |
| Nomi | Italiano per dominio, tabelle, endpoint e codici di errore; inglese per suffissi tecnici (`Service`, `Repository`, `Controller`); tabelle in `snake_case` singolare |
| Configurazione | Profilo `locale`; utente e password del database da variabili d'ambiente (nomi nel README); chiave del token in `BIBLIOTECA_JWT_KEY` (A-01, A-10) |
| Fuso orario | `Europe/Rome` per applicazione e connessione JDBC (A-11); nessun uso di `NOW()` o `CURDATE()`: l'ora viene da un `Clock` iniettato (C-03) |

## Architettura e sicurezza (2.1)

- Monolite modulare con cinque livelli: presentazione (browser), web (`PageController`, controller REST, gestione errori), sicurezza (trasversale), servizi (logica e transazioni), persistenza (Spring Data JPA, Hibernate, HikariCP, MySQL InnoDB).
- Tre principi: le regole stanno solo nei servizi; il database è l'ultima difesa (vincoli `UNIQUE`); il tempo si inietta.
- Token JWT firmato HS256 (chiave simmetrica di almeno 256 bit), emesso e verificato da Spring Security OAuth2 Resource Server con Jose; durata 8 ore, nessun refresh token; cookie `BIBLIOTECA_TOKEN` (`HttpOnly`, `SameSite=Lax`, `Secure` con HTTPS) letto da un `BearerTokenResolver` personalizzato (D-03, A-01, A-02).
- CSRF: cookie `XSRF-TOKEN` leggibile dal JavaScript, rinviato nell'intestazione `X-XSRF-TOKEN` su `POST` e `PUT`, compresi accesso e preiscrizione (A-03, API-08).
- Password: hash BCrypt (RNF-01); da 8 a 72 byte, nessun altro vincolo (RNF-09). Password provvisoria (registrazione allo sportello, account del personale): 12 caratteri casuali con `SecureRandom`, mostrata una sola volta, mai nei log; il token porta il claim `cambio_password` e finché non è cambiata ogni chiamata, tranne EP-01…EP-04, risponde 403 `CAMBIO_PASSWORD_RICHIESTO` (A-04, API-09, API-13).
- Logout: cancella il cookie; nessuna revoca lato server, il token resta valido fino alla scadenza (A-05, limite del prototipo).
- Ruoli: UTENTE, OPERATORE, BIBLIOTECARIO, AMMINISTRATORE; BIBLIOTECARIO ⊃ OPERATORE; più ruoli = unione (D-08). Matrice di 15 funzioni, 47 celle negate, uguale in 1.4, 2.4.6 e nei menu di 2.5.
- Prenotazioni senza check-in: job `@Scheduled(cron = "0 * * * * *")` ogni minuto al secondo 0 e query di disponibilità che considera libere le prenotazioni già scadute (D-09, C-11).

## Modello dei dati (2.2)

- 13 tabelle: `ruolo`, `utente`, `utente_ruolo`, `tessera`, `genere`, `autore`, `titolo`, `titolo_autore`, `copia`, `prestito`, `spazio`, `risorsa`, `prenotazione`; nessuna cancellazione fisica (`ON DELETE RESTRICT`, flag `attivo`, `ritirata`, `attiva`; M-07).
- Colonne generate (sola lettura per l'applicazione): `tessera.data_scadenza` (inizio validità + 12 mesi, ultimo giorno incluso, M-10), `prestito.copia_in_prestito` (RB-07), `prenotazione.slot_occupato` (RB-16). I due `UNIQUE` su queste colonne sono `uq_prestito_copia_aperto` e `uq_prenotazione_slot` (M-08).
- La fascia non è un'entità: è `prenotazione.inizio_fascia` (M-01). Tipi: `DATE` per i giorni, `DATETIME` per gli istanti, mai `TIMESTAMP` (M-09).
- Stati memorizzati: tessera (IN_ATTESA, ATTIVA) e prenotazione (CONFERMATA, ANNULLATA, UTILIZZATA, MANCATA_PRESENTAZIONE). Calcolati: tessera scaduta, prestito aperto o in ritardo, blocco, copia in prestito, risorsa libera (M-06).
- Query ricorrenti Q-01…Q-11 (§2.2.6), tra cui la tessera valida (Q-01), la disponibilità di un titolo (Q-03), la Smart Query delle risorse libere (Q-08) e la chiusura delle prenotazioni (Q-11); sette query dei KPI (§2.2.7).
- Isolamento: `REPEATABLE READ` predefinito; il blocco sulla riga dell'utente è la **prima** lettura della transazione (C-05), con un solo ordine di blocco: utente, copia o risorsa, prestito o prenotazione; il job di chiusura blocca una prenotazione alla volta (C-11); `@Transactional` solo sui servizi (C-06).
- Ricerca: indici `FULLTEXT` su titolo e autore; parole di meno di 3 caratteri o nella lista di InnoDB ignorate (API-18). Misura su 18.000 titoli e 25.000 copie: 95° percentile al massimo 3,0 ms con gli indici e fino a 121 ms senza (da ripetere in Fase 4).
- Dimensione del database di prova: circa 10 MB di dati e 6 MB di indici (3.500 utenti, circa 14.000 prestiti all'anno, circa 12.000 prenotazioni in 90 giorni).

## Diagrammi UML (2.3)

- Cinque sequenze: SD-1 prestito (UC-03), SD-2 restituzione (UC-04), SD-3 prenotazione (UC-08), SD-4 annullamento e check-in (UC-09, UC-10), SD-5 chiusura automatica (UC-11). Quattro stati: ST-1 tessera, ST-2 prenotazione, ST-3 prestito, ST-4 copia.
- Il dominio contiene le regole che dipendono solo dai propri dati (`Tessera.valida`, `Prestito.inRitardo`, `Fascia.checkInValido`…); i servizi orchestrano e bloccano (C-02). `Fascia` è un oggetto valore con i confronti al minuto (C-04).
- Eccezioni: `RisorsaNonTrovataException` (404) e `RegolaDiBusinessViolataException` (409 con `CodiceErrore`); un solo `GestoreErrori` con `ErroreDto` (C-10).
- `catalogo` legge la tabella `prestito` in sola lettura per la disponibilità, senza dipendere dalle classi di `prestiti` (C-01).
- Decisioni confermate dall'autore: rinnovo anche se valida, con i giorni residui sommati (C-07, API-17); annullamento solo con tessera valida (C-08); smarrimento come restituzione con ritiro della copia (C-09); 403 per l'annullamento di una prenotazione altrui (C-12).

## API REST (2.4)

| Area | Endpoint |
| --- | --- |
| Autenticazione | 4 (EP-01…EP-04) |
| Tesseramento e utenze | 9 (EP-05…EP-13) |
| Account del personale | 6 (EP-14…EP-19) |
| Catalogo | 12 (EP-20…EP-31) |
| Prestiti | 5 (EP-32…EP-36) |
| Spazi e prenotazioni | 14 (EP-37…EP-50) |
| Reportistica | 7 (EP-51…EP-57) |

- Prefisso `/api/v1`, JSON UTF-8, campi in `camelCase` italiano; date `AAAA-MM-GG`, istanti `AAAA-MM-GGThh:mm:ss` senza fuso, ora di `Europe/Rome` (API-01).
- Azioni come `POST` su sotto-risorse (`/attivazione`, `/rinnovo`, `/annullamento`, `/check-in`, `/restituzioni`, `/ritiro`, `/disattivazione`); `PUT` sostituisce la risorsa; nessuna `PATCH` (API-02). I dati personali stanno sotto `/me/...` e l'utente è sempre quello del token (API-03).
- Successo: 200, 201 con `Location` (non per la preiscrizione), 204 per uscita e cambio password (API-04). Paginazione: `pagina` da 0, `dimensione` 20 (massimo 100), risposta `Pagina<T>` (API-06).
- 46 codici applicativi: 1 × 400, 2 × 401, 3 × 403, 9 × 404, 31 × 409 (compreso `CONFLITTO_DI_CONCORRENZA`, per timeout di blocco e deadlock). Corpo unico `ErroreDto { codice, messaggio, istante, percorso, campi }` (API-05). Ordine dei controlli: 401, 403, 400, poi i controlli del servizio nell'ordine delle sequenze di 2.3 (API-07).
- Preiscrizione solo da anonimo (API-11); l'utente modifica solo la propria email (API-12); non si può togliere né disattivare l'ultimo amministratore attivo (API-14); chiudere una risorsa non annulla le prenotazioni future (API-15); check-in da hh:00:00 a hh:15:59 (API-16); rinnovo senza tetto (API-17); nessuna chiave di idempotenza (API-20).
- Il Sistema (UC-11) non ha endpoint: è il job interno.

## Mockup (2.5)

18 schermate, pagine HTML con Bootstrap 5.3 locale in `Mockup/` (screenshot a 375 e 1280 px). Menu costruito dal guscio Thymeleaf con i ruoli della sessione; un percorso senza il ruolo giusto risponde 403 anche se il menu non lo offre (G-03, G-04).

| ID | Schermata | Percorso | Chi la usa |
| --- | --- | --- | --- |
| S-01 | Accesso | `/accesso` | Chiunque |
| S-02 | Preiscrizione | `/preiscrizione` | Visitatore |
| S-03 | Catalogo: ricerca e risultati | `/catalogo` | Chiunque |
| S-04 | Scheda del titolo | `/catalogo/{id}` | Chiunque |
| S-05 | Disponibilità e prenotazione degli spazi | `/spazi` | Chiunque (prenota solo l'utente) |
| S-06 | Le mie prenotazioni | `/me/prenotazioni` | Utente |
| S-07 | I miei prestiti | `/me/prestiti` | Utente |
| S-08 | Il mio profilo | `/me/profilo` | Utente |
| S-09 | Banco prestiti: prestito e restituzione | `/prestiti/registra` | Operatore, bibliotecario |
| S-10 | Prestiti in corso e in ritardo | `/prestiti` | Operatore, bibliotecario |
| S-11 | Check-in delle prenotazioni | `/prenotazioni/check-in` | Operatore, bibliotecario |
| S-12 | Utenti: ricerca e scheda | `/utenti` | Operatore, bibliotecario |
| S-13 | Registrazione di un utente allo sportello | `/utenti/nuovo` | Operatore, bibliotecario |
| S-14 | Titoli e copie | `/titoli/gestione` | Bibliotecario |
| S-15 | Gestione degli spazi | `/spazi/gestione` | Amministratore |
| S-16 | Personale e ruoli | `/personale` | Amministratore |
| S-17 | Dashboard amministrativa | `/dashboard` | Amministratore |
| S-18 | Cambio della password | `/password` | Chiunque abbia un account |

- Errori: 400 sotto i campi; 401 torna a S-01; 403 `CAMBIO_PASSWORD_RICHIESTO` va a S-18; 403 `ACCESSO_NEGATO` pagina «Non hai i permessi»; dopo un 409 si ricaricano solo i dati interessati (G-05).
- Pulsanti disabilitati con il motivo scritto accanto; la regola resta applicata dal server (G-06). Tabelle a schede sotto i 768 px (G-07). Accessibilità: etichette visibili, «Vai al contenuto», `role="status"` e `role="alert"`, contrasto di almeno 4,5:1 (misurato 6,3:1 al minimo), nessuno scorrimento orizzontale a 375 e 1280 px (G-08).
- Grafici della dashboard: SVG nei mockup; in Fase 3 si sceglie tra libreria locale e SVG generato dal JavaScript (G-10).

## Tracciabilità e verifiche (2.6)

- Matrici generate dai documenti: RF → UC → EP → schermate → diagrammi → tabelle (§2.6.5.1), UC (§2.6.5.2), RB con codici di errore e schermate (§2.6.5.3), RNF (§2.6.5.4), funzioni della matrice dei permessi (§2.6.5.5).
- Senza endpoint, per scelta: RF-CAT-05 (Could), RF-CAT-06 e RF-PRE-05 (Won't), RF-SAL-05 (job interno).
- 18 verifiche automatiche e per lettura eseguite, nessuna incoerenza sostanziale; quattro diciture corrette (§2.6.4).
- Identificativi: RB 19, RF 29, RNF 9, UC 21, D 11, A 11, M 11, Q 11, C 12, SD 5, ST 4, API 20, EP 57, G 12, S 18, K 3.

## Da fare all'inizio della Fase 3

- V-01 e V-02 (§2.6.7): `mvn dependency:tree` per escludere Jackson 2 e controllo dei nomi degli starter di Spring Boot 4 (Thymeleaf, JPA, validazione) e della versione di Maven.
- Poi: script del database (da `schema.sql`) con dati dimostrativi e sintetici; entità, repository, servizi, controller; Spring Security con cookie e CSRF; pagine Thymeleaf e JavaScript; dashboard; README con installazione ed esecuzione; commit regolari.
- Le altre verifiche di Fase 3 sono V-03…V-26 in §2.6.7; i casi di test di Fase 4 si aggiungono alla matrice.

## Limiti del prototipo da riportare nel report (Fase 5)

- Logout senza revoca lato server (A-05); nessuna chiave di idempotenza (API-20).
- Annullamento con tessera scaduta non consentito (C-08); motivo del ritiro di una copia non conservato (M-11); nessuno storico dei rinnovi né dell'operatore che registra prestiti e check-in (M-11).
- Nessun annullamento in blocco delle prenotazioni di una risorsa chiusa (G-11).
- Accessibilità provata solo in modo automatico e con Chromium (2.5); misure di prestazione da un solo computer (2.2).
- Non realizzati: copertine (RF-CAT-05), lista d'attesa (RF-CAT-06), rinnovo dei prestiti (RF-PRE-05).
