# Registro dei difetti trovati nella Fase 4

Versione v1.3 – 14/12/2026 (aggiunte le prove manuali; chiusura della Fase 4 il 27/10/2026). Raccoglie i difetti trovati dai test scritti o eseguiti nella Fase 4 (causa, effetto, correzione). I difetti della Fase 3 sono in `docs/02-implementazione/note-per-il-report.md`.

Fonti: esecuzioni di `.\mvnw.cmd test` del passo 4.0 (26/10/2026, lunedì) e della verifica di partenza del passo 4.6 (27/10/2026, martedì).

| n. | Passo | Test che lo ha trovato | Sintomo | Causa | Correzione (commit) | Stato |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | `SpaziAdminHttpTest#ilConteggioDelleFutureNonIncludeQuelleGiaIniziate` | Il test fallisce con `SQLException` (codice 3819, vincolo `ck_pren_fascia` violato) quando è eseguito di lunedì | Il test inseriva con SQL una prenotazione del «giorno prima»; di lunedì quel giorno è domenica e il vincolo del database vieta le fasce della domenica (RB-13). Difetto del test, non del codice di produzione: l'orologio del test saltava già la domenica per «oggi», ma non per «ieri» | Il giorno passato è il sabato quando «oggi» è lunedì (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge …» | Corretto |
| 2 | 4.6 | `PrenotazioniHttpTest#prenotabileDipendeDallOraDallaFinestraDiSetteGiorni` | Il test fallisce di martedì (`containsOnly(false)` su una lista vuota); 690 test eseguiti, 1 fallito | Il test chiedeva le fasce di «oggi meno due giorni»; di martedì quel giorno è domenica, la sala è chiusa e `fasce` è vuota. Stesso tipo del n. 1: difetto del test, legato al calendario, non del codice di produzione (la domenica chiusa è provata da `ladomenicaESempreChiusa`) | Il giorno passato passa da `giornoAperto(…)`, che salta la domenica (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge il test della finestra di prenotazione …» | Corretto |

## Passo 4.2: nessun difetto del codice di produzione

I 55 test aggiunti in 4.2 (`UtentiHttpTest`, `PersonaleHttpTest`, `ControlliTrasversaliHttpTest`, `ValidazioneHttpTest` e tre aggiunte) hanno provato, su 57 endpoint, 119 coppie endpoint-codice, il CSRF su 30 endpoint non GET, la password provvisoria su 53, circa 250 dati non validi e l'ordine dei controlli, e non hanno trovato difetti nel codice di produzione. Gli unici cambiamenti del passo sono ai test. Due ipotesi sbagliate durante la scrittura (non difetti): un parametro con tre spazi nell'indirizzo va scritto con gli spazi veri e non con `%20`, perché `MockMvc` codifica due volte; una `POST` senza corpo né `Content-Type` risponde 400 `RICHIESTA_NON_VALIDA`, non 415 come ipotizzato.

## Passi 4.3, 4.4 e 4.5: nessun difetto del codice di produzione

Gli scenari nel browser (4.3, 72 verifiche, 0 fallite), i casi limite (4.4, sette test nuovi) e le misure formali (4.5, 30 giri di concorrenza con 2, 8 e 32 processi) non hanno trovato difetti nel codice di produzione.

Durante il passo 4.5 il primo tentativo di misura della concorrenza è fallito per **errori degli strumenti di prova**, non dell'applicazione (4.5 §4.5.6, punto 3): (1) il corpo JSON era alterato dalla riga di comando di Windows e il server rispondeva correttamente 400; (2) alcuni posti scelti per la prova erano già occupati nei dati sintetici e il server rispondeva correttamente 409, quindi in alcuni giri i successi erano 0. Lo script ora passa il corpo in Base64 e sceglie i posti liberi con l'API di disponibilità. Non sono difetti e non sono numerati.

## Prove manuali del 14/12/2026: sei difetti di interfaccia

Trovati provando l'applicazione da un telefono vero (`prove-manuali.md`, PM-01). I test automatici non li potevano vedere: non guardano cosa resta fuori dallo schermo né quanto è chiaro un testo.

| n. | Sintomo | Causa | Correzione |
| --- | --- | --- | --- |
| 3 | Al banco prestiti, dopo un prestito o una restituzione, da telefono si vedevano solo i campi svuotarsi | L'avviso con l'esito è in cima alla pagina e restava fuori schermo | La pagina porta in vista l'avviso senza spostare il cursore (`banco.js`) |
| 4 | Si poteva confermare una prenotazione senza sapere che non si sarebbe potuta annullare | Il passo di conferma non diceva nulla sul limite | Avviso nel riquadro di conferma quando il limite è già passato (`spazi.js`, `spazi.html`) |
| 5 | Con la password vuota compariva «non deve essere spazio» | Messaggio predefinito di `@NotBlank` | Messaggi propri per l'accesso e `ValidationMessages.properties` per gli altri campi |
| 6 | «Il limite era le 09:00» | Frase sbagliata | «Il termine era alle 09:00» (`mie-prenotazioni.js`) |
| 7 | «Vale la data scritta dalla risposta» | Espressione da programmatore | Testo comprensibile per l'operatore (`banco.js`, `utenti.js`) |
| 8 | La domanda di conferma era allineata a destra sul telefono | La cella delle azioni allinea a destra tutto il contenuto | Domanda a tutta larghezza, allineata a sinistra (`app.css`) |

Dopo le correzioni la suite ha dato 690 test, 0 falliti, 0 errori, 0 saltati e le pagine sono state riprovate sul telefono.

## Chiusura del registro

Alla chiusura della Fase 4 il registro aveva 2 difetti, entrambi di test e nessuno del codice di produzione. Le prove manuali del 14/12/2026 ne hanno aggiunti 6 di interfaccia, tutti corretti.
