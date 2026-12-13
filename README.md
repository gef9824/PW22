# PW22 – Biblioteca Civica

Piattaforma per la gestione di una biblioteca civica: catalogo e prestiti dei libri, prenotazione dei posti nelle sale di lettura e di studio e della sala per gruppi, tesseramento degli utenti, gestione del personale e cruscotto con sette indicatori. È il prototipo del progetto d'esame PW22; analisi, progettazione, note di implementazione e test sono nella cartella `docs`.

> **Tutti i dati sono inventati.** Utenti, codici fiscali, e-mail (dominio `.example`), ISBN e titoli dei dati dimostrativi e sintetici sono fittizi.

## Che cosa serve

| Strumento | Versione | Note |
| --- | --- | --- |
| Java (JDK) | 21 | `java -version` |
| Maven | non serve installarlo | si usa il wrapper: `./mvnw` (Linux, macOS, Git Bash) o `.\mvnw.cmd` (Windows); scarica Maven 3.9.16 la prima volta |
| MySQL | 8.0.x (almeno 8.0.16, per i vincoli `CHECK`) | con il client `mysql` nel `PATH` |
| Chrome | recente | solo per la prova nel browser (`scripts/e2e`) |
| PowerShell | 5.1 o successivo | per `scripts/carica-database.ps1` (su Linux e macOS c'è l'alternativa qui sotto) |

Non servono Node né librerie JavaScript: le pagine usano solo Bootstrap, che arriva con Maven (WebJars).

## 1. Il database

Una volta sola, con l'account amministratore di MySQL. Al posto di `<PASSWORD_SCELTA_DA_TE>` scrivi una password tua e **non metterla in nessun file del progetto**.

```sql
CREATE DATABASE biblioteca CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE biblioteca_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'biblioteca_user'@'localhost' IDENTIFIED BY '<PASSWORD_SCELTA_DA_TE>';
GRANT ALL PRIVILEGES ON biblioteca.* TO 'biblioteca_user'@'localhost';
GRANT ALL PRIVILEGES ON biblioteca_test.* TO 'biblioteca_user'@'localhost';
```

`biblioteca` serve all'applicazione, `biblioteca_test` ai test. I test **cancellano** i dati del loro schema, perciò il suo nome deve finire con `_test`, altrimenti si rifiutano di partire.

## 2. Le variabili d'ambiente

Nessuna password e nessuna chiave sta nei file: si impostano nel terminale da cui si avvia l'applicazione.

| Variabile | A che cosa serve |
| --- | --- |
| `BIBLIOTECA_DB_UTENTE` | utente MySQL (predefinito `biblioteca_user`) |
| `BIBLIOTECA_DB_PASSWORD` | password di quell'utente |
| `BIBLIOTECA_DB_URL` | facoltativa: indirizzo del database (predefinito `jdbc:mysql://localhost:3306/biblioteca`) |
| `BIBLIOTECA_JWT_KEY` | chiave che firma gli accessi: 32 byte casuali in Base64 |
| `BIBLIOTECA_TEST_DB_URL` | solo per i test: ad esempio `jdbc:mysql://localhost:3306/biblioteca_test` |

**PowerShell** (la password si legge senza mostrarla; la chiave si genera e non si stampa):

```powershell
$env:BIBLIOTECA_DB_UTENTE = 'biblioteca_user'
$env:BIBLIOTECA_DB_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringAuto([Runtime.InteropServices.Marshal]::SecureStringToBSTR((Read-Host -AsSecureString 'Password di biblioteca_user')))
$byte = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($byte)
$env:BIBLIOTECA_JWT_KEY = [Convert]::ToBase64String($byte)
$env:BIBLIOTECA_TEST_DB_URL = 'jdbc:mysql://localhost:3306/biblioteca_test'
```

**bash** (Linux, macOS, Git Bash):

```bash
export BIBLIOTECA_DB_UTENTE=biblioteca_user
read -rsp 'Password di biblioteca_user: ' BIBLIOTECA_DB_PASSWORD; echo; export BIBLIOTECA_DB_PASSWORD
export BIBLIOTECA_JWT_KEY="$(openssl rand -base64 32)"
export BIBLIOTECA_TEST_DB_URL=jdbc:mysql://localhost:3306/biblioteca_test
```

Le variabili valgono solo per quella finestra. Se manca la chiave, nel profilo `local` l'applicazione ne genera una per quella sola esecuzione: gli accessi non sopravvivono a un riavvio. Una chiave non Base64 o più corta di 32 byte è rifiutata all'avvio.

## 3. Lo schema e i dati

`scripts/carica-database.ps1` **cancella e ricrea le tabelle** dello schema indicato, perciò vuole `-Conferma`. Legge utente e password dalle variabili sopra.

```powershell
# schema vuoto con i soli dati di riferimento (4 ruoli, 3 spazi)
./scripts/carica-database.ps1 -Database biblioteca -Conferma

# schema + dati dimostrativi: pochi dati leggibili per provare l'applicazione
./scripts/carica-database.ps1 -Database biblioteca -Dati dimostrativi -Conferma

# schema + dati sintetici: i volumi della prova di prestazioni (18.000 titoli, 25.000 copie, 3.500 iscritti)
./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma
```

Le date dei dati dimostrativi sono relative al giorno del caricamento: conviene ricaricarli se sono passati molti giorni.

Senza PowerShell. Lo script dello schema contiene `CREATE DATABASE IF NOT EXISTS biblioteca` e `USE biblioteca;`, quindi lo schema `biblioteca` deve esistere anche se si carica solo `biblioteca_test`:

```bash
mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4 < src/main/resources/db/schema.sql
mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4 biblioteca < src/main/resources/db/dati-dimostrativi.sql

# per biblioteca_test si cambia la riga USE
sed 's/^USE biblioteca;/USE biblioteca_test;/' src/main/resources/db/schema.sql | mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4
mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4 biblioteca_test < src/main/resources/db/dati-dimostrativi.sql
```

## 4. Avvio

```powershell
.\mvnw.cmd spring-boot:run
```
```bash
./mvnw spring-boot:run
```

Poi apri **http://localhost:8080/**. La pagina iniziale è il catalogo; per entrare c'è «Accedi». Se il database non è stato caricato, l'applicazione si ferma all'avvio con un errore di validazione dello schema.

Il profilo attivo è `local`. Il file facoltativo `src/main/resources/application-local.properties` (modello: `application-local.properties.example`) è ignorato da Git e serve solo a sovrascrivere i valori; di norma bastano le variabili d'ambiente.

## 5. Gli account dei dati dimostrativi

Tutti gli account hanno la stessa password di sviluppo, scritta nell'intestazione di `src/main/resources/db/dati-dimostrativi.sql` (è fittizia: non usarla altrove).

| Ruolo | Account | Che cosa si può provare |
| --- | --- | --- |
| Amministratore | `anna.moretti@biblioteca.example` | dashboard, gestione degli spazi, personale e ruoli |
| Bibliotecario (ha anche le funzioni dell'operatore) | `bruno.santoro@biblioteca.example` (altri: Carla Vitale, Dario Ferri, Emma Caruso, Fabio Leone) | titoli e copie, banco prestiti, check-in, utenti |
| Operatore | `gloria.marino@biblioteca.example` (altro: Hugo Rinaldi) | banco prestiti, prestiti in corso, check-in, utenti |
| Utente con un prestito | `giulia.ferrari@utenti.example` | prenotare, annullare, i propri prestiti e il profilo |
| Utente con due prestiti | `marco.esposito@utenti.example` | |
| Utente al limite di 5 prestiti | `sara.romano@utenti.example` | rifiuto del sesto prestito |
| Utente con un prestito in ritardo | `luca.colombo@utenti.example` | avviso di ritardo |
| Utente bloccato per ritardo oltre 15 giorni | `elena.ricci@utenti.example` | rifiuto di nuovi prestiti |
| Tessere in attesa di attivazione | `paolo.greco@utenti.example`, `chiara.bruno@utenti.example` | attivazione allo sportello |
| Tessera scaduta | `andrea.gallo@utenti.example` | rinnovo, rifiuto di prestiti e prenotazioni |
| Utente con molte prenotazioni in un giorno | `davide.mancini@utenti.example` | limite di 4 prenotazioni al giorno |
| Altri utenti | `francesca.conti`, `martina.costa`, `simone.fontana` (`@utenti.example`) | storico di prestiti e prenotazioni per il cruscotto |

La copia `INV-000027` è ritirata dal servizio. Un visitatore senza accesso può cercare nel catalogo e vedere gli spazi.

## 6. I test

Servono `BIBLIOTECA_DB_UTENTE`, `BIBLIOTECA_DB_PASSWORD` e `BIBLIOTECA_TEST_DB_URL`, e le tabelle caricate nello schema `_test` (altrimenti la suite fallisce all'avvio con `Schema validation: missing table`):

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Conferma
.\mvnw.cmd test                  # tutta la suite, senza la prova di prestazioni
.\mvnw.cmd test -Pprestazioni    # solo le prove di prestazioni
.\mvnw.cmd test -Pcopertura      # suite con il rapporto JaCoCo in target/site/jacoco/index.html
```

Senza `BIBLIOTECA_TEST_DB_URL` i test che usano il database si saltano. Prova nel browser, scenari con gli screenshot, copertura degli errori dell'API, misure formali e scansione dei segreti si lanciano come descritto in [`docs/03-test/come-lanciare-le-prove.md`](docs/03-test/come-lanciare-le-prove.md).

## 7. Com'è fatto il progetto

```
src/main/java/it/biblioteca/
  comune/          eccezioni, errori in formato unico, paginazione, orologio (Clock), pagine e menu
  sicurezza/       accesso, token JWT in cookie, CSRF, regole di accesso, intestazioni di sicurezza
  tesseramento/    utenti, tessere, account del personale
  catalogo/        titoli, autori, generi, copie, ricerca
  prestiti/        prestito, restituzione, elenchi
  prenotazioni/    spazi, risorse, fasce, prenotazioni, job di chiusura
  reportistica/    i sette indicatori della dashboard
src/main/resources/
  db/              schema.sql, dati-dimostrativi.sql, dati-sintetici.sql
  templates/       pagine Thymeleaf (una cartella per modulo, guscio comune in comune/guscio.html)
  static/          css e js (solo JavaScript nativo)
src/test/          test di unità, HTTP (MockMvc) e di concorrenza su MySQL vero
scripts/           caricamento del database, prova nel browser, misure, controlli
docs/              analisi e progettazione, note di implementazione, test
```

I moduli hanno regole di dipendenza fisse, controllate da un test. Chi può fare che cosa sta in un'unica classe, `RegoleDiAccesso`, usata da sicurezza, menu e test.

## 8. Limiti noti, in breve

Il resto, con le ragioni, è in `docs/02-implementazione/note-per-il-report.md`.

- Prototipo didattico: una sola istanza, un solo MySQL; nessun HTTPS in locale (il cookie dell'accesso non è `Secure`); la disconnessione non revoca il token (valido 8 ore).
- Nessuna protezione contro i tentativi ripetuti di accesso; un errore interno imprevisto risponde 500 `ERRORE_INTERNO` senza dettagli (metodo, percorso e traccia vanno solo nel log, con l'`X-Request-Id` della risposta).
- Chiudere un posto non annulla le prenotazioni già confermate (la pagina dice quante restano).
- Provato con Chrome headless, a 1280 e a 375 px; non con un telefono, un lettore di schermo o un lettore di codici veri.
