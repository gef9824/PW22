# Fase 3 – Note per il report

Documento di lavoro, aggiornato a ogni passo della Fase 3. Raccoglie ciò che serve ai capitoli di test (Fase 4) e di report (Fase 5): limiti del prototipo, difetti trovati dai test, evidenze sperimentali. Non fa parte del report.

## Limiti del prototipo

| Limite | Origine | Passo |
| --- | --- | --- |
| Il logout cancella il cookie ma non revoca il token: chi ne ha una copia lo usa fino alla scadenza (8 ore). Provato da un test | A-05 | 3.3 |
| I ruoli stanno nel token: una modifica dei ruoli vale dal prossimo accesso. Un account disattivato resta operativo fino alla scadenza del token | A-05, 2.1 §2.1.6 | 3.3 |
| Nessun refresh token: dopo 8 ore si rifà l'accesso | A-01 | 3.3 |
| Nessuna chiave di idempotenza: un POST ripetuto è fermato dalle regole e dai vincoli, non da una chiave | API-20 | — |
| Annullamento di una prenotazione non consentito con la tessera scaduta | C-08 | — |
| Il motivo del ritiro di una copia non si conserva; nessuno storico dei rinnovi né dell'operatore che registra prestiti e check-in | M-11 | — |
| Chiudere una risorsa non annulla le prenotazioni future (la risposta ne indica il numero) | G-11, API-15 | — |
| Non esiste un endpoint per correggere i dati anagrafici di un dipendente senza il ruolo UTENTE (per EP-06…EP-11 «utente» è un account con il ruolo UTENTE) | decisione 3.3 | 3.3 |
| Nessuna protezione contro i tentativi ripetuti di accesso (blocco dopo N errori, ritardo, CAPTCHA) | nuovo | 3.3 |
| Un errore interno o la violazione di un vincolo non previsto risponde 500 senza codice del catalogo e senza messaggio (nessun dettaglio verso il client) | nuovo (3.2) | 3.2 |
| Il token CSRF non usa la codifica XOR contro BREACH (gestore semplice, valore del cookie = valore dell'intestazione). Accettabile per API JSON; da dichiarare | nuovo | 3.3 |
| In locale l'applicazione gira in HTTP: il cookie del token non è `Secure` (lo diventa con HTTPS). Se `BIBLIOTECA_JWT_KEY` manca, nel profilo `local` si genera una chiave e i token non sopravvivono al riavvio | A-02 | 3.3 |
| Prova nel browser: solo Chrome in modalità headless, solo controlli automatici (nessuna prova a occhio, nessun altro browser, nessun lettore di schermo) | nuovo | 3.3 |
| Misure di prestazione da un solo computer | — | — |
| Non realizzati: copertine (RF-CAT-05), lista d'attesa (RF-CAT-06), rinnovo dei prestiti (RF-PRE-05) | Fase 1 | — |

## Difetti trovati dai test durante il passo 3.3 (per il capitolo di test)

| Difetto | Come è emerso | Correzione |
| --- | --- | --- |
| Con `oauth2ResourceServer` il CSRF non si applicava a nessuna richiesta autenticata: la configurazione standard esclude dal CSRF le richieste con un bearer token, e qui il token è nel cookie | Il test dell'ordine dei controlli ricevette 201 invece di 403 su un POST senza `X-XSRF-TOKEN` | Filtro del token costruito a mano (`BearerTokenAuthenticationFilter`) |
| Con `sessionManagement(STATELESS)` ogni richiesta autenticata cancellava il cookie `XSRF-TOKEN` (`SessionManagementFilter` rigenera il token CSRF) e un POST dopo una GET dava 403 | Test del flusso con il «browser» di prova | Gestione delle sessioni disattivata, contesto di sicurezza solo nella richiesta; nessun `JSESSIONID` |
| `comune` importava classi di `tesseramento`, e `tesseramento` importava `sicurezza` (ciclo con `sicurezza`) | Controllo delle dipendenze tra moduli | Pagine e menu con i nomi dei ruoli come testo, `UtenteCorrente` in `comune`, validazione dei ruoli in `tesseramento`; test `DipendenzeTraModuliTest` |
| `ruolo.id` (`TINYINT UNSIGNED`) non accettato da Hibernate come `Integer` (V-03) | `ddl-auto=validate` | `Byte` |
| Dati dimostrativi: `titolo.anno_pubblicazione` ≥ 1450 rifiuta la data del 1321 della Commedia | Caricamento dello script | Anno della prima stampa (1472) |

## Verifiche programmate chiuse nel passo 3.3

V-03 (colonne `ENUM` con `@Enumerated(STRING)`, `CHAR`, `TINYINT UNSIGNED`: tutte accettate da `ddl-auto=validate`, salvo `ruolo.id` che richiede `Byte`), V-04 e V-05 (colonna generata `tessera.data_scadenza` in sola lettura e riletta con `@Generated` dopo inserimento e aggiornamento), V-06 sul MySQL vero per `uq_utente_cf`, `uq_utente_email`, `uq_tessera_utente`, V-08 (entità di tesseramento), V-10 (rinnovo: scaduta, valida, giorno della scadenza, in attesa, assente, senza tetto, 29 febbraio), V-13 (preiscrizione solo da anonimo), V-14 (CSRF con cookie, anche su accesso e preiscrizione, provato in Chrome), V-17 (password mai nei log a livello DEBUG e TRACE), V-20 (menu e guscio in un solo frammento) e, per le pagine S-01, S-02, S-18, V-22 (campo data `AAAA-MM-GG`) e V-23 (nessuna richiesta fuori da localhost).

## Evidenze sperimentali per INF/01

- **Blocco della riga dell'utente (C-05).** `UtenteRepository.findByIdForUpdate` è `SELECT … FOR UPDATE` come prima lettura della transazione. Prova: due rinnovi simultanei della stessa tessera (`ServiziTesseramentoTest`) danno 12 + 12 + 12 mesi, nessun aggiornamento perso.
- **Indici UNIQUE e nomi dei vincoli.** MySQL riporta il nome del vincolo nel messaggio (`for key 'genere.uq_genere_nome'`); `GestoreErrori` lo traduce nel 409 giusto.
- **Colonne generate.** `tessera.data_scadenza` = inizio + 12 mesi con `DATE_ADD(.., INTERVAL 12 MONTH)`; il calcolo in Java (`plusMonths(12)`) coincide anche il 29 febbraio e a fine mese.
- **Dati di prova.** 18.000 titoli, 25.000 copie, 3.500 iscritti (1.200 attivi, il 34%), 14.000 prestiti e 12.000 prenotazioni si caricano in circa 6 secondi (`dati-sintetici.sql`); 7,7 MB di dati e 7,0 MB di indici.
