# Registro dei difetti trovati nella Fase 4

Versione v1.0 – 26/10/2026. Raccoglie i difetti trovati dai test scritti o eseguiti nella Fase 4 (causa, effetto, correzione). I difetti della Fase 3 sono in `docs/02-implementazione/note-per-il-report.md`.

Fonti: esecuzioni di `.\mvnw.cmd test` del passo 4.0 (26/10/2026, lunedì).

| n. | Passo | Test che lo ha trovato | Sintomo | Causa | Correzione (commit) | Stato |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | `SpaziAdminHttpTest#ilConteggioDelleFutureNonIncludeQuelleGiaIniziate` | Il test fallisce con `SQLException` (codice 3819, vincolo `ck_pren_fascia` violato) quando lo si esegue di lunedì | Il test inseriva con SQL una prenotazione del «giorno prima»; di lunedì quel giorno è domenica e il vincolo del database vieta le fasce della domenica (RB-13). Difetto del test, non del codice di produzione: l'orologio del test saltava già la domenica per «oggi», ma non per «ieri» | Il giorno passato è il sabato quando «oggi» è lunedì (test corretto; produzione invariata) – vedi cronologia di Git, messaggio «Corregge …» | Corretto |

## Output del passo

Registro aperto nel passo 4.0 con il primo difetto; si aggiorna nei passi 4.2 e 4.4.
