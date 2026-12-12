# PW22 – Biblioteca Civica

Piattaforma per la gestione di una biblioteca civica: catalogo e prestiti dei libri, prenotazione dei posti nelle sale di lettura e di studio e della sala per gruppi, tesseramento degli utenti, gestione del personale e cruscotto con sette indicatori. È il prototipo del progetto d'esame PW22; analisi, progettazione, note di implementazione e test sono nella cartella `docs`.

> **Tutti i dati sono inventati.** Gli utenti, i codici fiscali, le e-mail (dominio `.example`), gli ISBN e i titoli dei dati dimostrativi e sintetici sono fittizi. Non c'è nessun dato reale in questo repository.

## Che cosa serve

| Strumento | Versione | Note |
| --- | --- | --- |
| Java (JDK) | 21 | `java -version` |
| Maven | non serve installarlo | si usa il wrapper del progetto: `./mvnw` (Linux, macOS, Git Bash) o `.\mvnw.cmd` (Windows). Scarica Maven 3.9.16 la prima volta |
| MySQL | 8.0.x (almeno 8.0.16, per i vincoli `CHECK`) | con il client a riga di comando `mysql` nel `PATH` |
| Chrome | recente, in `C:\Program Files\Google\Chrome\Application\chrome.exe` | solo per la prova nel browser (`scripts/e2e`); su un altro percorso si cambia la costante `CHROME` nello script |
| PowerShell | 5.1 o successivo | per `scripts/carica-database.ps1` (su Linux e macOS c'è l'alternativa a riga di comando qui sotto) |

Non servono Node, né librerie JavaScript: le pagine usano solo Bootstrap, che arriva con Maven (WebJars) e si serve dal proprio sito.

## 1. Il database

Si fa una volta sola con l'account amministratore di MySQL (qui `root`; la password la chiede il client). Al posto di `<PASSWORD_SCELTA_DA_TE>` scrivi una password tua e **non metterla in nessun file del progetto**.

```sql
CREATE DATABASE biblioteca CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE biblioteca_test CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER 'biblioteca_user'@'localhost' IDENTIFIED BY '<PASSWORD_SCELTA_DA_TE>';
GRANT ALL PRIVILEGES ON biblioteca.* TO 'biblioteca_user'@'localhost';
GRANT ALL PRIVILEGES ON biblioteca_test.* TO 'biblioteca_user'@'localhost';
```

L'utente non ha nessun privilegio globale: solo i suoi due schemi. `biblioteca` serve all'applicazione, `biblioteca_test` ai test e alle prove (i test **cancellano** i dati di quello schema, perciò il suo nome deve finire con `_test`: i test si rifiutano di partire altrimenti). Lo schema dell'applicazione richiede anche i privilegi di creare e cancellare tabelle per lo script di caricamento; un utente per l'esercizio vero potrebbe avere solo `SELECT`, `INSERT`, `UPDATE`, `DELETE` su `biblioteca`, ma questa riduzione non è stata provata.

## 2. Le variabili d'ambiente

Nessuna password e nessuna chiave sta nei file. Si impostano così, nella finestra del terminale da cui si avvia l'applicazione.

| Variabile | A che cosa serve |
| --- | --- |
| `BIBLIOTECA_DB_UTENTE` | utente MySQL (predefinito `biblioteca_user`) |
| `BIBLIOTECA_DB_PASSWORD` | password di quell'utente |
| `BIBLIOTECA_DB_URL` | facoltativa: indirizzo del database (predefinito `jdbc:mysql://localhost:3306/biblioteca`) |
| `BIBLIOTECA_JWT_KEY` | chiave che firma gli accessi: 32 byte casuali in Base64 |
| `BIBLIOTECA_TEST_DB_URL` | solo per i test e le prove: ad esempio `jdbc:mysql://localhost:3306/biblioteca_test` (lo schema deve finire con `_test`) |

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

Queste variabili valgono solo per quella finestra. Per averle sempre su Windows: Impostazioni → Variabili d'ambiente (della password e della chiave non si tiene copia nel progetto). Se la chiave manca, nel profilo `local` l'applicazione ne genera una per quella sola esecuzione (e lo scrive nel registro): gli accessi non sopravvivono a un riavvio. Una chiave non Base64 o più corta di 32 byte è rifiutata all'avvio.

## 3. Lo schema e i dati

`scripts/carica-database.ps1` **cancella e ricrea le tabelle** dello schema indicato, perciò vuole `-Conferma`. Legge utente e password dalle variabili sopra (la password non viene mai stampata).

```powershell
# schema vuoto con i soli dati di riferimento (4 ruoli, 3 spazi)
./scripts/carica-database.ps1 -Database biblioteca -Conferma

# schema + dati dimostrativi: pochi dati leggibili per provare l'applicazione
./scripts/carica-database.ps1 -Database biblioteca -Dati dimostrativi -Conferma

# schema + dati sintetici: i volumi della prova di prestazioni (18.000 titoli, 25.000 copie, 3.500 iscritti)
./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma
```

I giorni dei dati dimostrativi sono relativi alla data di caricamento (prestiti in ritardo, prenotazioni dei giorni seguenti): conviene ricaricarli se sono passati molti giorni.

Senza PowerShell (bash). Il file dello schema contiene la riga `USE biblioteca;` (e prima `CREATE DATABASE IF NOT EXISTS biblioteca`: lo schema `biblioteca` deve quindi esistere anche se si carica solo `biblioteca_test`, come al punto 1). Per `biblioteca`:

```bash
mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4 < src/main/resources/db/schema.sql
mysql -u "$BIBLIOTECA_DB_UTENTE" -p --default-character-set=utf8mb4 biblioteca < src/main/resources/db/dati-dimostrativi.sql
```

Per `biblioteca_test` si cambia la riga `USE` con `sed`:

```bash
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

Poi apri **http://localhost:8080/** nel browser. L'indirizzo iniziale porta al catalogo; per entrare c'è «Accedi». Se il database non è stato caricato, l'applicazione si ferma all'avvio con un errore di validazione dello schema (`ddl-auto=validate`).

**Profili.** Il profilo attivo è `local` (impostato in `application.properties`). Nei documenti di progetto (2.1, A-10) compare «profilo `locale`»: nel codice si chiama `local` (nota di 2.6). Il file facoltativo `src/main/resources/application-local.properties` (modello: `application-local.properties.example`) è ignorato da Git e serve solo a chi vuole sovrascrivere i valori: di norma bastano le variabili d'ambiente. Nei test si usa il profilo `test`, con la pianificazione disattivata.

## 5. Gli account dei dati dimostrativi

Tutti gli account hanno la stessa password di sviluppo, scritta nell'intestazione di `src/main/resources/db/dati-dimostrativi.sql` (è fittizia: non usarla altrove). Le e-mail del personale finiscono con `@biblioteca.example`, quelle degli utenti con `@utenti.example`.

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

La copia `INV-000027` è ritirata dal servizio. Un visitatore (senza accesso) può cercare nel catalogo e vedere gli spazi.

## 6. Le prove

Servono `BIBLIOTECA_DB_UTENTE`, `BIBLIOTECA_DB_PASSWORD` e `BIBLIOTECA_TEST_DB_URL` (schema che finisce in `_test`). I test **svuotano** quello schema.

Prima della prima esecuzione le tabelle vanno caricate nello schema `_test`, altrimenti la suite fallisce all'avvio (`Schema validation: missing table`). Senza PowerShell si usa il comando con `sed` del punto 3.

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Conferma
```

Poi si lanciano le prove:

```powershell
.\mvnw.cmd test                       # tutta la suite (la prova di prestazioni non c'e')
.\mvnw.cmd test -Pprestazioni         # solo le prove di prestazioni (caricano da sole i dati sintetici nello schema _test e lo lasciano vuoto)
```

- Senza `BIBLIOTECA_TEST_DB_URL` i test che usano il database si saltano e la suite lo segnala; con la variabile impostata nessun test deve risultare saltato.
- **Prova nel browser** (`scripts/e2e/ProvaBrowser.java`): pilota Chrome in modalità headless con il solo JDK. L'applicazione deve essere già in esecuzione **su uno schema `_test` con i dati dimostrativi** (per non toccare i dati veri). Avvio dell'applicazione su quello schema, in un terminale:

  ```powershell
  .\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.datasource.url=$env:BIBLIOTECA_TEST_DB_URL"
  ```

  e in un altro terminale (la cartella riceve le schermate; ogni scenario parte dai dati dimostrativi appena caricati):

  ```powershell
  ./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e            # accesso, preiscrizione, password
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e dashboard
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-a   # catalogo, spazi, area personale
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-b   # banco, check-in, utenti (usa anche il comando mysql)
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-c   # titoli, spazi, personale
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e csp
  ```

  Gli scenari cambiano i dati: vanno ricaricati prima di ripetere uno scenario. Lo scenario `schermate-b` registra un check-in vero solo se si lancia tra i minuti 0 e 12 di un'ora tra le 9 e le 18; altrimenti stampa una NOTA.
- **Scenari funzionali con gli screenshot** (modalità `scenari` di `ProvaBrowser`): percorre dieci scenari (ricerca, preiscrizione, prestito, prenotazione, check-in, dashboard, gestione, accesso negato) e salva gli screenshot e `didascalie.md` nella cartella indicata. Parte dai dati dimostrativi appena caricati e si ferma se non lo sono; le password provvisorie sono coperte da «[nascosta]» prima della foto. Il check-in vero dello scenario S6 funziona solo nella finestra utile (minuti 0–12 di un'ora tra le 9 e le 18, da lunedì a sabato): se la modalità parte dal minuto 50 in poi tra le 8 e le 17, stampa una NOTA e aspetta da sola l'ora seguente; negli altri casi fuori finestra salta il check-in vero e stampa una NOTA (da rilanciare in finestra, vedi `docs/03-test/prove-manuali.md`, PM-05).

  ```powershell
  ./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma
  java scripts/e2e/ProvaBrowser.java http://localhost:8080 docs/03-test/screenshot scenari
  ```

- **Copertura del codice** (JaCoCo, profilo `copertura`): `.\mvnw.cmd test -Pcopertura`. Esegue l'intera suite e scrive il rapporto in `target/site/jacoco/index.html` (la cartella `target` non è versionata). Alla prima esecuzione Maven scarica JaCoCo da Maven Central.
- **Copertura degli errori dell'API**: la suite scrive `target/copertura-errori.csv` con ogni coppia endpoint-codice verificata; dopo una suite completa `java scripts/controlla-copertura-errori.java` lo confronta con gli elenchi di `2.4_Progettazione_API.md` ed esce con 1 se ne manca una. Con una suite parziale fallisce, ed è voluto.
- **Misure formali** (`scripts/misure/`): servono i dati sintetici su uno schema `_test` (`./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma`) e, oltre alle variabili del punto 2, `BIBLIOTECA_TEST_DB_URL`.
  - `java scripts/misure/MisureDatabase.java docs/03-test/misure 20 3` misura indici e memorizzazione direttamente sul database (circa 5 minuti). Variabili: `BIBLIOTECA_DB_UTENTE`, `BIBLIOTECA_DB_PASSWORD`, `BIBLIOTECA_TEST_DB_URL`.
  - `java scripts/misure/MisureApplicazione.java tutto http://localhost:8081 docs/03-test/misure` misura accesso, comunicazione e concorrenza con più processi su un'applicazione avviata a parte sullo schema `_test` e sulla porta 8081 (circa 15 minuti; il comando `concorrenza` va lanciato dalla radice del repository). Richiede in più `BIBLIOTECA_PASSWORD_DEMO`, la password degli account sintetici: il valore non sta in nessun file di questo repository, è scritto nell'intestazione di `src/main/resources/db/dati-sintetici.sql`.
  - Gli script rifiutano gli schemi che non finiscono in `_test`; la misura di concorrenza crea prestiti e prenotazioni, perciò non va mai puntata all'applicazione che gira sui dati veri. Dettagli in `docs/03-test/4.5_Misure.md` §4.5.7.
- **Scansione dei segreti** (tutto il repository e tutta la cronologia di Git): `java scripts/scansione-segreti.java`. Non stampa mai i valori trovati, solo categoria, file e commit.

## 7. Com'è fatto il progetto

```
src/main/java/it/biblioteca/
  comune/          eccezioni, errori in formato unico, paginazione, orologio (Clock), PageController e menu
  sicurezza/       accesso, token JWT in cookie, CSRF, regole di accesso (RegoleDiAccesso), intestazioni di sicurezza
  tesseramento/    utenti, tessere, account del personale
  catalogo/        titoli, autori, generi, copie, ricerca
  prestiti/        prestito, restituzione, elenchi
  prenotazioni/    spazi, risorse, fasce, prenotazioni, job di chiusura
  reportistica/    i sette indicatori della dashboard
src/main/resources/
  db/              schema.sql, dati-dimostrativi.sql, dati-sintetici.sql
  templates/       pagine Thymeleaf (una cartella per modulo, guscio comune in comune/guscio.html)
  static/          css e js (nessuna libreria: solo JavaScript nativo)
src/test/          test di unita', HTTP (MockMvc) e di concorrenza su MySQL vero
scripts/           carica-database.ps1, scansione-segreti.java, controlla-copertura-errori.java, e2e/ProvaBrowser.java
  misure/          MisureDatabase.java, MisureApplicazione.java (misure formali, 4.5)
docs/
  01-analisi/      Fase 1 (analisi) e Fase 2 (progettazione: architettura, modello dati, UML, API, mockup, coerenza)
  02-implementazione/note-per-il-report.md   difetti trovati, limiti, verifiche chiuse ed evidenze della Fase 3
  03-test/         Fase 4: piano e copertura, endpoint ed errori, scenari (con screenshot), casi limite, misure (con i CSV in misure/), prove manuali, registro dei difetti e 4.6, la sezione di test per il report
```

I moduli hanno regole di dipendenza fisse (2.1, §2.1.5), controllate da un test. Chi può fare che cosa sta in un'unica classe, `RegoleDiAccesso`, usata da sicurezza, menu e test. Le pagine sono 18 (S-01…S-18, mockup in `docs/01-analisi/Fase_2/Mockup`) e le API 57 (`/api/v1`, specifica in `2.4_Progettazione_API.md`).

## 8. Limiti noti, in breve

Il resto, con le ragioni, è in `docs/02-implementazione/note-per-il-report.md`.

- Prototipo didattico: una sola istanza, un solo MySQL; nessun HTTPS in locale (il cookie dell'accesso non è `Secure`); la disconnessione non revoca il token (valido 8 ore).
- Nessuna protezione contro i tentativi ripetuti di accesso; un errore interno imprevisto risponde 500 con il codice `ERRORE_INTERNO` e senza dettagli (metodo, percorso e traccia sono solo nel log, insieme all'`X-Request-Id` della risposta).
- Chiudere un posto non annulla le prenotazioni già confermate (la pagina dice quante restano).
- Provato con Chrome headless, a 1280 e a 375 px; non con un telefono, un lettore di schermo o un lettore di codici veri.
