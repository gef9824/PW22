# Registro dei difetti trovati nella Fase 4

Versione v1.2 – 27/10/2026 (chiusura della Fase 4). Raccoglie i difetti trovati dai test scritti o eseguiti nella Fase 4 (causa, effetto, correzione). I difetti della Fase 3 sono in `docs/02-implementazione/note-per-il-report.md`.

Fonti: esecuzioni di `.\mvnw.cmd test` del passo 4.0 (26/10/2026, lunedì) e della verifica di partenza del passo 4.6 (27/10/2026, martedì).

| n. | Passo | Test che lo ha trovato | Sintomo | Causa | Correzione (commit) | Stato |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | `SpaziAdminHttpTest#ilConteggioDelleFutureNonIncludeQuelleGiaIniziate` | Il test fallisce con `SQLException` (codice 3819, vincolo `ck_pren_fascia` violato) quando lo si esegue di lunedì | Il test inseriva con SQL una prenotazione del «giorno prima»; di lunedì quel giorno è domenica e il vincolo del database vieta le fasce della domenica (RB-13). Difetto del test, non del codice di produzione: l'orologio del test saltava già la domenica per «oggi», ma non per «ieri» | Il giorno passato è il sabato quando «oggi» è lunedì (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge …» | Corretto |
| 2 | 4.6 | `PrenotazioniHttpTest#prenotabileDipendeDallOraDallaFinestraDiSetteGiorni` | Il test fallisce di martedì (`containsOnly(false)` su una lista vuota); 690 test eseguiti, 1 fallito | Il test chiedeva le fasce di «oggi meno due giorni»; di martedì quel giorno è domenica, la sala è chiusa e `fasce` è vuota. Stesso tipo del n. 1: difetto del test, legato al calendario, non del codice di produzione (la domenica chiusa è provata da `ladomenicaESempreChiusa`) | Il giorno passato passa da `giornoAperto(…)`, che salta la domenica (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge il test della finestra di prenotazione …» | Corretto |

## Passo 4.2: nessun difetto del codice di produzione

I 55 test aggiunti in 4.2 (`UtentiHttpTest`, `PersonaleHttpTest`, `ControlliTrasversaliHttpTest`, `ValidazioneHttpTest` e tre aggiunte) hanno provato, su 57 endpoint, 119 coppie endpoint-codice, il CSRF su 30 endpoint non GET, la password provvisoria su 53, circa 250 dati non validi e l'ordine dei controlli, e non hanno trovato difetti nel codice di produzione. Gli unici cambiamenti del passo sono ai test. Due ipotesi sbagliate durante la scrittura (non difetti): un parametro con tre spazi nell'indirizzo va scritto con gli spazi veri e non con `%20`, perché `MockMvc` codifica due volte; una `POST` senza corpo né `Content-Type` risponde 400 `RICHIESTA_NON_VALIDA`, non 415 come si poteva temere.

## Passi 4.3, 4.4 e 4.5: nessun difetto del codice di produzione

Gli scenari nel browser (4.3, 72 verifiche, 0 fallite), i casi limite (4.4, sette test nuovi) e le misure formali (4.5, 30 giri di concorrenza con 2, 8 e 32 processi) non hanno trovato difetti nel codice di produzione.

Durante il passo 4.5 il primo tentativo di misura della concorrenza è fallito per **errori degli strumenti di prova**, non dell'applicazione (4.5 §4.5.6, punto 3): (1) il corpo JSON era alterato dalla riga di comando di Windows e il server rispondeva correttamente 400; (2) alcuni posti scelti per la prova erano già occupati nei dati sintetici e il server rispondeva correttamente 409, quindi in alcuni giri i successi erano 0. Lo script ora passa il corpo in Base64 e sceglie i posti liberi con l'API di disponibilità. Non sono difetti e non sono numerati.

## Output del passo

Registro aperto nel passo 4.0 con il primo difetto; il secondo (test legato al giorno della settimana) è stato trovato all'avvio del passo 4.6. I passi 4.2, 4.3, 4.4 e 4.5 non hanno trovato difetti di produzione. Registro chiuso con la Fase 4: 2 difetti, entrambi di test, nessuno del codice di produzione.
