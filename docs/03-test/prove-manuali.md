# Prove manuali (da fare a mano)

Documento della Fase 4 (Test), versione v1.1, 14/12/2026. Elenca le prove che solo chi usa il prototipo può fare: richiedono un telefono vero, uno screen reader, un lettore di codici o un computer su cui non c'è mai stato il progetto. Ogni riga ha passi, esito atteso e tre colonne da compilare (esito, data, note). Non compilare le caselle prima di aver fatto la prova: i campi vuoti dicono «non ancora fatta».

**Fonti usate.** 2.6 §2.6.7 (V-25, V-26), 2.5 (G-06, G-07, G-08), `README.md` §1–§6, `4.3_Scenari_funzionali.md`, `docs/02-implementazione/note-per-il-report.md` (limiti delle prove nel browser).

**Come scrivere l'esito.** `Superato`, `Non superato` (con il motivo nelle note) o `Non applicabile`. Nessuna password, chiave o indirizzo con credenziali nelle note: la password degli account dimostrativi è nell'intestazione di `src/main/resources/db/dati-dimostrativi.sql`.

| N. | Prova | Perché serve | Esito | Data | Note |
| --- | --- | --- | --- | --- | --- |
| PM-01 | V-25 su un telefono vero: S-05, S-09, S-15 | Le prove a 375 px usano Chrome headless: non provano il dito, la tastiera a schermo, la rotazione | Superato | 14/12/2026 | Pixel 11 Pro con Chrome, applicazione sul PC in HTTP, telefono collegato tramite VPN. Provati la prenotazione di un posto (S-05), prestito e restituzione (S-09) e la richiesta di chiusura di un posto, poi annullata (S-15); l'aggiunta di un posto non è stata provata. La rotazione è stata provata su «Le mie prenotazioni». Nessuno scorrimento orizzontale, la tastiera non copre i campi, nessun problema di tocco segnalato. Trovati sei difetti di interfaccia (`difetti-fase-4.md`, n. 3–8), corretti e riprovati lo stesso giorno |
| PM-02 | V-26 con uno screen reader (NVDA su Windows): pulsanti disabilitati | I controlli automatici verificano `aria-describedby` e `aria-label`, non ciò che lo screen reader legge | | | |
| PM-03 | Lettore di codici fisico, o simulato, che manda Tab invece di Invio | S-09 è provata solo con Invio (e con Tab per spostarsi tra i campi) | Superato | 14/12/2026 | Simulato dalla tastiera del PC con Chrome, senza lettore fisico. Con Tab la ricerca non parte, né per l'utente né per la copia, e il cursore passa al pulsante di ricerca; non compare un messaggio d'errore. **Limite:** il lettore va configurato con il suffisso Invio |
| PM-04 | Prova del README da zero con privilegi minimi e Maven con la cache vuota | L'avvio da zero del passo 3.9 è stato fatto con l'utente e la cache del computer di sviluppo | | | |
| PM-05 | Check-in vero con dati veri (solo se lo scenario S6 ha stampato una NOTA) | Lo scenario S6 gira solo tra i minuti 0 e 12 di un'ora tra le 9 e le 18 | | | |
| PM-06 | (facoltativa) Un secondo browser: Firefox o Edge | Le prove nel browser sono solo con Chrome | | | |

## PM-01 – V-25 su un telefono vero (S-05, S-09, S-15)

**Preparazione.** Telefono e computer sulla stessa rete. Avvia l'applicazione come da `README.md` §4. Trova l'indirizzo del computer nella rete locale (per esempio con `ipconfig`) e apri sul telefono `http://<indirizzo-del-computer>:8080/`. Se la pagina non si apre, il firewall di Windows blocca la porta 8080: consentila solo per la rete privata e solo per questa prova, poi togli la regola. L'applicazione gira in HTTP: i cookie non sono `Secure`, è voluto in sviluppo (README §8).

| Passo | Pagina | Che cosa fare | Atteso |
| --- | --- | --- | --- |
| 1 | S-05 `/spazi` | Da utente (account dimostrativo `giulia.ferrari@utenti.example`) scegli spazio, giorno, fascia e posto, fino a «Conferma la prenotazione» | Nessuno scorrimento orizzontale; giorni, fasce e posti sono facili da toccare senza sbagliare; il pulsante di conferma si vede senza zoom; con il telefono in orizzontale la pagina resta leggibile |
| 2 | S-09 `/prestiti/registra` | Da operatore (`gloria.marino@biblioteca.example`) cerca un utente per codice fiscale e una copia; registra il prestito e poi la restituzione | La tastiera a schermo non copre i campi durante la digitazione; i pulsanti sono facili da toccare; i messaggi di errore si leggono senza scorrere di lato |
| 3 | S-15 `/spazi/gestione` | Da amministratore (`anna.moretti@biblioteca.example`) apri uno spazio, aggiungi un posto, apri la conferma di chiusura di un posto | Le tabelle dei posti non escono dallo schermo; «Chiudi», «Modifica» e i campi sono facili da toccare; la conferma di chiusura è leggibile per intero |

**Registra nelle note:** modello e sistema del telefono, browser e versione, eventuali pagine con scorrimento orizzontale. Se un passo non riesce, descrivi dove (schermata e azione) e fai uno screenshot senza password.

## PM-02 – V-26 con uno screen reader (NVDA)

**Preparazione.** Installa NVDA (gratuito) e avvia Firefox o Chrome. Avvia l'applicazione come da README §4. Accendi NVDA, apri la pagina e naviga con le frecce (modalità «sfoglia»): un pulsante disabilitato non riceve il fuoco con Tab, ma NVDA lo legge con le frecce su e giù.

| Passo | Pagina | Pulsante disabilitato | Atteso: NVDA legge |
| --- | --- | --- | --- |
| 1 | S-05 `/spazi` | Una fascia già iniziata (oggi), o troppo lontana | Il nome della fascia, la parola «non disponibile» (o equivalente) e il motivo scritto dentro il pulsante |
| 2 | S-06 `/me/prenotazioni` | «Annulla» di una prenotazione non più annullabile (per ottenerlo serve una prenotazione della fascia in corso) | Il nome del pulsante, «non disponibile» e la descrizione «Non più annullabile…» collegata con `aria-describedby` |
| 3 | S-09 `/prestiti/registra` | «Registra il prestito» prima di aver scelto utente e copia | Il pulsante e il motivo scritto accanto |
| 4 | S-11 `/prenotazioni/check-in` | «Registra il check-in» di una prenotazione futura | Il pulsante e la situazione «Apre il …» o «Apre alle …» |
| 5 | S-14 `/titoli/gestione` | «Ritira dal servizio» di una copia in prestito | Il pulsante e «prima si registra la restituzione» |

**Registra nelle note:** screen reader e versione, browser, e per ogni passo il testo letto (anche se diverso dall'atteso). Un pulsante letto senza motivo è un difetto da annotare in `difetti-fase-4.md`.

## PM-03 – Lettore di codici che manda Tab invece di Invio

**Contesto.** S-09 cerca l'utente e la copia quando il campo riceve Invio, come fa un lettore configurato con il suffisso «Invio». Molti lettori sono configurati con il suffisso Tab: la prova dice che cosa succede in quel caso. Se non hai un lettore fisico, simula il suo comportamento: scrivi il codice nel campo e premi Tab.

| Passo | Che cosa fare | Atteso |
| --- | --- | --- |
| 1 | Apri S-09, scrivi nel campo dell'utente un codice fiscale dei dati dimostrativi (per esempio `DEMOUTE000000001`) e premi Tab | **Da stabilire con questa prova.** Ipotesi di progetto: la ricerca parte solo con Invio, quindi con Tab il cursore passa al campo successivo senza cercare |
| 2 | Ripeti nel campo della copia con un codice di inventario libero (per esempio `INV-000003`) | Idem |
| 3 | Se la ricerca non parte con Tab, annota come si presenta la pagina (messaggi? pulsante ancora fermo?) | Se non c'è nessun messaggio, va dichiarato come limite nel report: il lettore va configurato con il suffisso Invio |

**Registra nelle note:** come si è comportata la pagina nei passi 1 e 2 e se serve una correzione.

## PM-04 – Prova del README da zero

**Preparazione.** Un computer (o un utente di sistema) in cui il progetto non è mai stato avviato, con JDK 21 e MySQL 8.0.16 o successivo.

| Passo | Che cosa fare | Atteso |
| --- | --- | --- |
| 1 | Con l'account amministratore di MySQL esegui i comandi di `README.md` §1: `CREATE DATABASE` per `biblioteca` e `biblioteca_test`, `CREATE USER` e `GRANT ALL PRIVILEGES` sui due schemi soltanto (nessun privilegio globale) | I comandi riescono; `SHOW GRANTS FOR 'biblioteca_user'@'localhost'` mostra solo i due schemi |
| 2 | Clona il repository in una cartella nuova | Nessun file di credenziali nel clone |
| 3 | Svuota la cache di Maven per questa prova: `.\mvnw.cmd test -Dmaven.repo.local=<cartella-vuota>` (la cartella deve essere nuova) | Maven scarica le dipendenze e la suite parte; la prima esecuzione è lenta |
| 4 | Imposta le variabili d'ambiente di §2 (la password senza scriverla in un file), carica schema e dati dimostrativi (§3) e lancia `.\mvnw.cmd test` | Suite verde, 0 test saltati |
| 5 | Avvia l'applicazione (§4), accedi con un account dimostrativo e fai una prenotazione | Funziona; l'avvio non chiede altro |
| 6 | Lancia `java scripts/scansione-segreti.java` | Nessun segreto trovato |

**Registra nelle note:** il tempo della prima esecuzione, ogni passo del README che non bastava o era sbagliato (da correggere nel README).

## PM-05 – Check-in vero (solo se serve)

Lo scenario S6 (`4.3_Scenari_funzionali.md`) registra un check-in vero solo se parte tra i minuti 0 e 12 di un'ora tra le 9 e le 18, da lunedì a sabato. Se l'ultima esecuzione ha stampato una NOTA su S6, ricarica i dati e rilancia la modalità `scenari` in quella finestra:

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma
java scripts/e2e/ProvaBrowser.java http://localhost:8080 docs/03-test/screenshot scenari
```

L'applicazione deve essere in esecuzione su `biblioteca_test` (`come-lanciare-le-prove.md`). Atteso: i passi di S6 «VERIFICATO» e due screenshot del check-in (`checkin-elenco-nella-finestra`, `checkin-registrato`).

## PM-06 – Secondo browser (facoltativa)

Con Firefox o Edge: catalogo e ricerca (S-03), accesso, prenotazione di un posto (S-05) e annullamento (S-06). Atteso: stesso comportamento di Chrome, nessun errore nella console degli strumenti per sviluppatori. Annota il browser e la versione.
