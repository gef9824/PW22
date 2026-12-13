# Come si lanciano le prove

Dettagli che il README riassume. Servono le variabili d'ambiente del README (punto 2), in particolare `BIBLIOTECA_TEST_DB_URL`. Tutti gli script rifiutano gli schemi il cui nome non finisce in `_test`.

## Suite Maven

- `.\mvnw.cmd test` esegue tutta la suite tranne le prove di prestazioni. Senza `BIBLIOTECA_TEST_DB_URL` i test che usano il database si saltano e la suite lo segnala; con la variabile impostata nessun test deve risultare saltato.
- `.\mvnw.cmd test -Pprestazioni` esegue solo le prove di prestazioni: caricano da sole i dati sintetici nello schema `_test` e alla fine lo lasciano vuoto.
- `.\mvnw.cmd test -Pcopertura` esegue l'intera suite con JaCoCo e scrive il rapporto in `target/site/jacoco/index.html`. Alla prima esecuzione Maven scarica JaCoCo da Maven Central.

## Copertura degli errori dell'API

La suite scrive `target/copertura-errori.csv` con ogni coppia endpoint-codice verificata. Dopo una suite completa, `java scripts/controlla-copertura-errori.java` lo confronta con gli elenchi di `2.4_Progettazione_API.md` ed esce con 1 se ne manca una. Con una suite parziale fallisce, ed è voluto.

## Prova nel browser

`scripts/e2e/ProvaBrowser.java` pilota Chrome in modalità headless con il solo JDK. Cerca Chrome in `C:\Program Files\Google\Chrome\Application\chrome.exe`; su un altro percorso si cambia la costante `CHROME` nello script.

L'applicazione deve essere già in esecuzione su uno schema `_test` con i dati dimostrativi, per non toccare i dati veri. In un terminale:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--spring.datasource.url=$env:BIBLIOTECA_TEST_DB_URL"
```

In un altro terminale (la cartella riceve le schermate; ogni scenario parte dai dati dimostrativi appena caricati):

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e               # accesso, preiscrizione, password
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e dashboard
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-a   # catalogo, spazi, area personale
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-b   # banco, check-in, utenti (usa anche il comando mysql)
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e schermate-c   # titoli, spazi, personale
java scripts/e2e/ProvaBrowser.java http://localhost:8080 $env:TEMP\e2e csp
```

Gli scenari cambiano i dati: vanno ricaricati prima di ripetere uno scenario. `schermate-b` registra un check-in vero solo se parte tra i minuti 0 e 12 di un'ora tra le 9 e le 18; altrimenti stampa una NOTA.

## Scenari funzionali con gli screenshot

La modalità `scenari` di `ProvaBrowser` percorre dieci scenari (ricerca, preiscrizione, prestito, prenotazione, check-in, dashboard, gestione, accesso negato) e salva gli screenshot e `didascalie.md` nella cartella indicata. Parte dai dati dimostrativi appena caricati e si ferma se non lo sono; le password provvisorie sono coperte da «[nascosta]» prima della foto.

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Dati dimostrativi -Conferma
java scripts/e2e/ProvaBrowser.java http://localhost:8080 docs/03-test/screenshot scenari
```

Il check-in vero dello scenario S6 funziona solo nella finestra utile: minuti 0–12 di un'ora tra le 9 e le 18, da lunedì a sabato. Se la modalità parte dal minuto 50 in poi tra le 8 e le 17, stampa una NOTA e aspetta da sola l'ora seguente; negli altri casi fuori finestra salta il check-in vero e stampa una NOTA (da rilanciare in finestra, vedi `prove-manuali.md`, PM-05).

## Misure formali

Servono i dati sintetici su uno schema `_test`:

```powershell
./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma
```

- `java scripts/misure/MisureDatabase.java docs/03-test/misure 20 3` misura indici e memorizzazione direttamente sul database (circa 5 minuti).
- `java scripts/misure/MisureApplicazione.java tutto http://localhost:8081 docs/03-test/misure` misura accesso, comunicazione e concorrenza con più processi su un'applicazione avviata a parte sullo schema `_test` e sulla porta 8081 (circa 15 minuti; il comando `concorrenza` va lanciato dalla radice del repository). Richiede anche `BIBLIOTECA_PASSWORD_DEMO`, la password degli account sintetici, scritta nell'intestazione di `src/main/resources/db/dati-sintetici.sql`.

La misura di concorrenza crea prestiti e prenotazioni: non va mai puntata all'applicazione che gira sui dati veri. Dettagli in `4.5_Misure.md`, §4.5.7.

## Scansione dei segreti

`java scripts/scansione-segreti.java` controlla tutto il repository e tutta la cronologia di Git. Non stampa mai i valori trovati, solo categoria, file e commit.

## Note sull'ambiente

- L'utente MySQL del README non ha privilegi globali, solo i suoi due schemi. Sullo schema dell'applicazione ha anche i privilegi di creare e cancellare tabelle, che servono allo script di caricamento; in esercizio potrebbe bastare `SELECT`, `INSERT`, `UPDATE`, `DELETE` su `biblioteca`, ma questa riduzione non è stata provata.
- Per avere le variabili d'ambiente in ogni finestra, su Windows: Impostazioni → Variabili d'ambiente. Della password e della chiave non si tiene copia nel progetto.
