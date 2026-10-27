# Registro dei difetti trovati nella Fase 4

Versione v1.1 – 27/10/2026. Raccoglie i difetti trovati dai test scritti o eseguiti nella Fase 4 (causa, effetto, correzione). I difetti della Fase 3 sono in `docs/02-implementazione/note-per-il-report.md`.

Fonti: esecuzioni di `.\mvnw.cmd test` del passo 4.0 (26/10/2026, lunedì) e della verifica di partenza del passo 4.6 (27/10/2026, martedì).

| n. | Passo | Test che lo ha trovato | Sintomo | Causa | Correzione (commit) | Stato |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | `SpaziAdminHttpTest#ilConteggioDelleFutureNonIncludeQuelleGiaIniziate` | Il test fallisce con `SQLException` (codice 3819, vincolo `ck_pren_fascia` violato) quando lo si esegue di lunedì | Il test inseriva con SQL una prenotazione del «giorno prima»; di lunedì quel giorno è domenica e il vincolo del database vieta le fasce della domenica (RB-13). Difetto del test, non del codice di produzione: l'orologio del test saltava già la domenica per «oggi», ma non per «ieri» | Il giorno passato è il sabato quando «oggi» è lunedì (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge …» | Corretto |
| 2 | 4.6 | `PrenotazioniHttpTest#prenotabileDipendeDallOraDallaFinestraDiSetteGiorni` | Il test fallisce di martedì (`containsOnly(false)` su una lista vuota); 690 test eseguiti, 1 fallito | Il test chiedeva le fasce di «oggi meno due giorni»; di martedì quel giorno è domenica, la sala è chiusa e `fasce` è vuota. Stesso tipo del n. 1: difetto del test, legato al calendario, non del codice di produzione (la domenica chiusa è provata da `ladomenicaESempreChiusa`) | Il giorno passato passa da `giornoAperto(…)`, che salta la domenica (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge il test della finestra di prenotazione …» | Corretto |

## Passo 4.2: nessun difetto del codice di produzione

I 55 test aggiunti in 4.2 (`UtentiHttpTest`, `PersonaleHttpTest`, `ControlliTrasversaliHttpTest`, `ValidazioneHttpTest` e tre aggiunte) hanno provato, su 57 endpoint, 119 coppie endpoint-codice, il CSRF su 30 endpoint non GET, la password provvisoria su 53, circa 250 dati non validi e l'ordine dei controlli, e non hanno trovato difetti nel codice di produzione. Gli unici cambiamenti del passo sono ai test. Due ipotesi sbagliate durante la scrittura (non difetti): un parametro con tre spazi nell'indirizzo va scritto con gli spazi veri e non con `%20`, perché `MockMvc` codifica due volte; una `POST` senza corpo né `Content-Type` risponde 400 `RICHIESTA_NON_VALIDA`, non 415 come si poteva temere.

## Output del passo

Registro aperto nel passo 4.0 con il primo difetto; si aggiorna nei passi 4.2 e 4.4.
