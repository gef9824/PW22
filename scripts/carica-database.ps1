<#
.SYNOPSIS
  Ricrea le tabelle del database dallo script dello schema e, a richiesta, carica i dati di prova.

.DESCRIPTION
  ATTENZIONE: cancella e ricrea tutte le tabelle del database indicato (DROP TABLE nello schema).
  Per questo serve il parametro -Conferma. Il database deve esistere gia'.
  Utente e password si leggono da BIBLIOTECA_DB_UTENTE e BIBLIOTECA_DB_PASSWORD (la password non viene mai stampata).
  Lo schema (src/main/resources/db/schema.sql) non viene modificato: la sola riga "USE biblioteca;" e'
  sostituita al volo con il database di destinazione.

.PARAMETER Database
  Nome del database (predefinito: biblioteca). Per i test usare biblioteca_test.

.PARAMETER Dati
  nessuno (solo schema e dati di riferimento), dimostrativi (poche righe leggibili per le demo)
  oppure sintetici (volumi di RNF-05: 18.000 titoli, 25.000 copie, 3.500 iscritti).

.EXAMPLE
  ./scripts/carica-database.ps1 -Conferma
  ./scripts/carica-database.ps1 -Database biblioteca_test -Dati sintetici -Conferma
#>
param(
    [string]$Database = 'biblioteca',
    [ValidateSet('nessuno', 'dimostrativi', 'sintetici')]
    [string]$Dati = 'nessuno',
    [switch]$Conferma
)

$ErrorActionPreference = 'Stop'

if (-not $Conferma) {
    throw "Questo comando cancella e ricrea le tabelle di '$Database'. Rilancialo con -Conferma per procedere."
}
if ($Database -notmatch '^[A-Za-z0-9_]+$') {
    throw "Nome di database non valido: $Database"
}
foreach ($nome in 'BIBLIOTECA_DB_UTENTE', 'BIBLIOTECA_DB_PASSWORD') {
    if (-not [Environment]::GetEnvironmentVariable($nome)) { throw "Variabile d'ambiente mancante: $nome" }
}
if (-not (Get-Command mysql -ErrorAction SilentlyContinue)) {
    throw "Il client 'mysql' non e' nel PATH (di solito C:\Program Files\MySQL\MySQL Server 8.0\bin)."
}

$radice = Split-Path -Parent $PSScriptRoot
$cartellaDb = Join-Path $radice 'src\main\resources\db'
$schema = Join-Path $cartellaDb 'schema.sql'

# La password passa al client tramite MYSQL_PWD, solo per questo processo.
$env:MYSQL_PWD = $env:BIBLIOTECA_DB_PASSWORD
$argomentiBase = @('--user', $env:BIBLIOTECA_DB_UTENTE, '--host', 'localhost', '--default-character-set=utf8mb4')

function Esegui-Script([string]$percorso, [string]$database) {
    $sorgente = ($percorso -replace '\\', '/')
    & mysql @argomentiBase --database $database --execute "source $sorgente"
    if ($LASTEXITCODE -ne 0) { throw "Errore nell'esecuzione di $percorso" }
}

try {
    $testo = [System.IO.File]::ReadAllText($schema, [System.Text.Encoding]::UTF8)
    if ($testo -notmatch '(?m)^USE biblioteca;') { throw 'Nello schema non trovo la riga "USE biblioteca;".' }
    $temporaneo = Join-Path ([System.IO.Path]::GetTempPath()) "schema-$Database.sql"
    $testo = $testo -replace '(?m)^USE biblioteca;', "USE $Database;"
    [System.IO.File]::WriteAllText($temporaneo, $testo, (New-Object System.Text.UTF8Encoding($false)))

    Write-Host "Schema su '$Database'..."
    Esegui-Script $temporaneo $Database
    Remove-Item $temporaneo -ErrorAction SilentlyContinue

    if ($Dati -ne 'nessuno') {
        Write-Host "Dati $Dati su '$Database'..."
        $cronometro = [System.Diagnostics.Stopwatch]::StartNew()
        Esegui-Script (Join-Path $cartellaDb "dati-$Dati.sql") $Database
        Write-Host ("Dati caricati in {0:N1} s." -f $cronometro.Elapsed.TotalSeconds)
    }
    Write-Host 'Fatto.'
}
finally {
    Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
}
