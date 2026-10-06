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
| La ricerca per titolo e per autore usa l'indice FULLTEXT di InnoDB: i termini di meno di 3 caratteri o nella lista predefinita (inglese) di InnoDB sono scartati e restituiti in `terminiIgnorati`; si cerca solo per prefisso di parola (non a metà parola) e senza ordinamento per pertinenza. Le parole italiane comuni di 3 o più caratteri («del», «della», «per», «con») non sono ignorate e restano termini obbligatori | API-18, 2.2 §2.2.8 | 3.4 |
| Il criterio ISBN accetta solo ISBN di 13 cifre (trattini e spazi ignorati): un ISBN-10 dà 400 | decisione 3.4 | 3.4 |
| La disponibilità dei titoli si calcola a ogni richiesta (nessuna cache) | RNF-05 | 3.4 |
| ~~Il ritiro di una copia non blocca la riga: con ritiro e prestito simultanei poteva risultare una copia ritirata con un prestito aperto~~ **Chiuso nel passo 3.5**: prestito, restituzione e ritiro bloccano la riga della copia (ordine utente, copia, prestito) e si mettono in fila | C-09 | 3.4 → 3.5 |
| Prestito, restituzione e ritiro si serializzano per utente e per copia: una richiesta che aspetta il blocco resta ferma fino a un massimo di `innodb_lock_wait_timeout` (50 s di MySQL, non modificato), poi la richiesta fallisce con un errore del server (500 senza codice; non provato). Con transazioni brevi non si è mai visto nelle prove, ma non è escluso | decisione 3.5 | 3.5 |
| Per prendere libri un account deve avere il ruolo UTENTE: un dipendente senza quel ruolo dà 404 `UTENTE_NON_TROVATO` in EP-32 (coerente con A-06 e con la decisione sull'«utente» del passo 3.3) | decisione 3.3 | 3.5 |
| I dati dimostrativi e sintetici calcolano le date con `CURDATE()` del server MySQL, mentre l'applicazione usa `Europe/Rome`: se i fusi differiscono, nelle ore a cavallo della mezzanotte i giorni di ritardo dei dati di prova possono risultare sfasati di un giorno. Non riguarda i dati veri, che hanno sempre la data del `Clock` | nuovo | 3.5 |
| `Location` di EP-24 e EP-25 punta a risorse senza lettura per id (non esistono `GET /autori/{id}` e `GET /generi/{id}`) | API-04 | 3.4 |
| Non realizzati: copertine (RF-CAT-05), lista d'attesa (RF-CAT-06), rinnovo dei prestiti (RF-PRE-05) | Fase 1 | — |

## Difetti trovati dai test durante il passo 3.3 (per il capitolo di test)

| Difetto | Come è emerso | Correzione |
| --- | --- | --- |
| Con `oauth2ResourceServer` il CSRF non si applicava a nessuna richiesta autenticata: la configurazione standard esclude dal CSRF le richieste con un bearer token, e qui il token è nel cookie | Il test dell'ordine dei controlli ricevette 201 invece di 403 su un POST senza `X-XSRF-TOKEN` | Filtro del token costruito a mano (`BearerTokenAuthenticationFilter`) |
| Con `sessionManagement(STATELESS)` ogni richiesta autenticata cancellava il cookie `XSRF-TOKEN` (`SessionManagementFilter` rigenera il token CSRF) e un POST dopo una GET dava 403 | Test del flusso con il «browser» di prova | Gestione delle sessioni disattivata, contesto di sicurezza solo nella richiesta; nessun `JSESSIONID` |
| `comune` importava classi di `tesseramento`, e `tesseramento` importava `sicurezza` (ciclo con `sicurezza`) | Controllo delle dipendenze tra moduli | Pagine e menu con i nomi dei ruoli come testo, `UtenteCorrente` in `comune`, validazione dei ruoli in `tesseramento`; test `DipendenzeTraModuliTest` |
| `ruolo.id` (`TINYINT UNSIGNED`) non accettato da Hibernate come `Integer` (V-03) | `ddl-auto=validate` | `Byte` |
| Dati dimostrativi: `titolo.anno_pubblicazione` ≥ 1450 rifiuta la data del 1321 della Commedia | Caricamento dello script | Anno della prima stampa (1472) |
| `istante` degli errori (e ogni `LocalDateTime`) usciva con i microsecondi, contro `AAAA-MM-GGThh:mm:ss` di API-01 | Prova di formato del passo 3.4 (V-16) | Serializzatore dedicato in `ConfigurazioneJson` |
| La ricerca per autore impiegava 6,7 s su 18.000 titoli e 7.000 autori: il piano di MySQL per `t.id IN (SELECT … MATCH …)` con `ORDER BY … LIMIT` era sbagliato (gli stessi conteggi, senza ordinamento, 3 ms) | Misura sull'applicazione con i dati sintetici, prima di chiudere il passo | Tabella derivata con `DISTINCT` al posto di `IN`: 19 ms. Prova di regressione `RicercaPrestazioniTest` |

## Verifiche programmate chiuse nel passo 3.3

V-03 (colonne `ENUM` con `@Enumerated(STRING)`, `CHAR`, `TINYINT UNSIGNED`: tutte accettate da `ddl-auto=validate`, salvo `ruolo.id` che richiede `Byte`), V-04 e V-05 (colonna generata `tessera.data_scadenza` in sola lettura e riletta con `@Generated` dopo inserimento e aggiornamento), V-06 sul MySQL vero per `uq_utente_cf`, `uq_utente_email`, `uq_tessera_utente`, V-08 (entità di tesseramento), V-10 (rinnovo: scaduta, valida, giorno della scadenza, in attesa, assente, senza tetto, 29 febbraio), V-13 (preiscrizione solo da anonimo), V-14 (CSRF con cookie, anche su accesso e preiscrizione, provato in Chrome), V-17 (password mai nei log a livello DEBUG e TRACE), V-20 (menu e guscio in un solo frammento) e, per le pagine S-01, S-02, S-18, V-22 (campo data `AAAA-MM-GG`) e V-23 (nessuna richiesta fuori da localhost).

## Difetti e rischi trovati nel passo 3.5

| Difetto o rischio | Come è emerso | Correzione |
| --- | --- | --- |
| Prestito e ritiro simultanei sulla stessa copia riuscivano entrambi (copia ritirata con un prestito aperto), il limite di C-09 | Esperimento: tolti i due `FOR UPDATE` della copia, `ConcorrenzaPrestitiTest` fallisce al primo giro con `[201, 200]` | Blocco della riga della copia in `PrestitoService.registra`, `restituisci` e `CopiaService.ritira`; con il blocco la stessa prova passa in 33 giri su 33, con i due ordini di arrivo |
| Il blocco dell'utente con `findByIdForUpdate` carica l'entità, e `Utente` carica subito i ruoli con una seconda interrogazione non bloccante: sotto REPEATABLE READ lo snapshot nasceva prima del blocco della copia, e le letture successive (copia già in prestito?) potevano ignorare un prestito appena confermato | Ragionamento su C-05 prima di scrivere il codice | `UtenteService.bloccaRiga`: `SELECT id … FOR UPDATE` nativo, senza caricare l'entità; il blocco della copia segue subito e nessuna lettura non bloccante lo precede |
| Il blocco per ritardo e il conteggio dei prestiti avevano query già scritte nel passo 3.3 per la scheda utente | Decisione del passo 3.3 | `PrestitoService` le riusa tramite `UtenteService` (nessuna query duplicata in `PrestitoRepository`) |

## Verifiche programmate chiuse nel passo 3.5

V-09 per RB-07, RB-08 e prestito contro ritiro: sei richieste simultanee sulla stessa copia danno un solo prestito (5 giri), con quattro prestiti già aperti solo una delle quattro richieste diventa il quinto (3 giri) e da zero otto richieste danno esattamente 5 prestiti (3 giri), sei restituzioni simultanee ne chiudono una (3 giri); il registro dei vincoli prova che l'indice `uq_prestito_copia_aperto` non interviene (la seconda richiesta è fermata dal controllo, dopo il blocco). V-12 (`@Transactional` effettivo: un ritiro rifiutato lascia la copia in servizio, un prestito rifiutato non modifica nessun dato). V-04 e V-05 per `prestito.data_scadenza` (colonna generata riletta dopo l'inserimento, uguale al calcolo in Java a 30 giorni). V-03 e V-08 per l'entità `Prestito`. V-06 dal vivo per `uq_prestito_copia_aperto` (inserimento diretto). Il controllo della tessera è solo in `TesseraService` (test sui sorgenti). Casi limite RB: 5° e 6° prestito, giorno 30 e 31, 15 e 16 giorni di ritardo (dominio e HTTP), restituzione con tessera scaduta e da utente bloccato.

## Verifiche programmate chiuse nel passo 3.4

V-15 (`Pagina<T>` con le sole cinque chiavi di API-06, senza i campi di `Page` di Spring; EP-20 aggiunge `terminiIgnorati`), V-16 (date `AAAA-MM-GG`, istanti `AAAA-MM-GGThh:mm:ss` senza frazioni e senza fuso, provato con il `JsonMapper` vero; i DTO del catalogo non hanno campi data, l'anno di pubblicazione e' un numero), V-03 e V-08 per le entita' del catalogo (`genere.id` e `titolo.anno_pubblicazione` `SMALLINT` come `Short`, `titolo.isbn` `CHAR(13)`), V-06 dal vivo anche per `uq_titolo_isbn`, `uq_copia_inventario` e `uq_genere_nome`, V-18 (OpenAPI non adottato: la specifica e' 2.4 e la matrice di accesso dei test e' letta dal documento).

## Evidenze sperimentali per INF/01

- **Blocco della riga dell'utente (C-05).** `UtenteRepository.findByIdForUpdate` è `SELECT … FOR UPDATE` come prima lettura della transazione. Prova: due rinnovi simultanei della stessa tessera (`ServiziTesseramentoTest`) danno 12 + 12 + 12 mesi, nessun aggiornamento perso.
- **Indici UNIQUE e nomi dei vincoli.** MySQL riporta il nome del vincolo nel messaggio (`for key 'genere.uq_genere_nome'`); `GestoreErrori` lo traduce nel 409 giusto.
- **Colonne generate.** `tessera.data_scadenza` = inizio + 12 mesi con `DATE_ADD(.., INTERVAL 12 MONTH)`; il calcolo in Java (`plusMonths(12)`) coincide anche il 29 febbraio e a fine mese.
- **Piano di esecuzione e FULLTEXT (RNF-05).** La stessa ricerca per autore (`+rossi*`, 450 titoli su 18.000) costa 3 ms con una tabella derivata e 6,7 s con `IN (SELECT … MATCH …)` quando c'e' un ordinamento con LIMIT. Dopo la correzione i 95° percentili lato server (applicazione, dati sintetici, 20 ripetizioni): titolo 34 ms, autore 25 ms, autore solo disponibili 55 ms, ISBN 5 ms, genere 15 ms, titolo solo disponibili 82 ms. Misure del passo 3.4, da ripetere in Fase 4.
- **Ordine dei blocchi e isolamento (C-05).** Prestito, restituzione e ritiro prendono i blocchi sempre nell'ordine utente → copia → prestito: un solo ordine, nessun blocco reciproco. Sotto REPEATABLE READ le letture non bloccanti usano lo snapshot nato alla prima lettura; il blocco `FOR UPDATE` legge invece l'ultimo dato confermato. Per questo il blocco dell'utente è un `SELECT id … FOR UPDATE` che non fa partire altre letture e il blocco della copia lo segue subito: quando arrivano i controlli (tessera, ritardo, conteggio, copia già in prestito) lo snapshot è posteriore a ogni prestito già confermato.
- **Esperimento sul blocco della copia.** Senza i due `FOR UPDATE` della copia un prestito e un ritiro simultanei riescono entrambi al primo tentativo (`[201, 200]`); con i blocchi, in 33 tentativi con sfasamenti da 0 a 80 ms tra le richieste, il prestito arriva per primo 15 volte e il ritiro 18, e in nessun caso si ottiene una copia ritirata con un prestito aperto.
- **Mix di operazioni.** 96 richieste simultanee (prestiti, restituzioni e ritiri su 4 copie e 6 utenti, in 12 ondate da 8) danno 12 × 200, 12 × 201 e 72 × 409: nessun errore del server, nessun blocco reciproco, e i vincoli (una copia un prestito, un utente al massimo 5) restano veri.
- **Concorrenza sui vincoli di unicita'.** Otto richieste simultanee con lo stesso ISBN, o lo stesso codice di inventario, danno un solo 201 e sette 409, per tre giri: tutti i 42 conflitti sono arrivati dall'indice univoco del database (`uq_titolo_isbn`, `uq_copia_inventario`), perche' le richieste hanno superato insieme il controllo anticipato del servizio. Nessun 500.
- **Dati di prova.** 18.000 titoli, 25.000 copie, 3.500 iscritti (1.200 attivi, il 34%), 14.000 prestiti e 12.000 prenotazioni si caricano in circa 6 secondi (`dati-sintetici.sql`); 7,7 MB di dati e 7,0 MB di indici.
