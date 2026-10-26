# Didascalie degli screenshot (passo 4.3)

Generato da `java scripts/e2e/ProvaBrowser.java … scenari`. Dati: solo quelli dimostrativi, caricati su uno schema `_test`. Nessuno screenshot mostra una password: le password provvisorie sono coperte dalla scritta «[nascosta]» prima della foto, e le password digitate nei moduli non sono mai nella schermata.

| NN | File | Didascalia | Scenario | Pagina | Larghezza (px) |
| --- | --- | --- | --- | --- | ---: |
| 01 | `01-catalogo-pagina-iniziale.png` | Il catalogo visto da un visitatore: il menu offre solo Catalogo e Spazi. | S1 Ricerca nel catalogo (UC-01) | S-03 | 1280 |
| 02 | `02-catalogo-ricerca-per-titolo.png` | Ricerca per titolo «promessi»: un risultato con il numero di copie disponibili. | S1 Ricerca nel catalogo (UC-01) | S-03 | 1280 |
| 03 | `03-scheda-titolo.png` | Scheda del titolo: dati bibliografici e disponibilita' delle copie. | S1 Ricerca nel catalogo (UC-01) | S-04 | 1280 |
| 04 | `04-catalogo-nessun-risultato.png` | Flusso alternativo 2a: nessun risultato, la pagina lo dice e suggerisce di togliere i filtri. | S1 Ricerca nel catalogo (UC-01) | S-03 | 1280 |
| 05 | `05-catalogo-telefono.png` | Il catalogo su telefono (375 px): una colonna, nessuno scorrimento orizzontale. | S1 Ricerca nel catalogo (UC-01) | S-03 | 375 |
| 06 | `06-preiscrizione-modulo.png` | Preiscrizione online: il modulo compilato (le password si scrivono dopo e non compaiono nella foto). | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-02 | 1280 |
| 07 | `07-preiscrizione-inviata.png` | Conferma: la preiscrizione e' inviata, la tessera resta in attesa fino al passaggio allo sportello. | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-02 | 1280 |
| 08 | `08-profilo-tessera-in-attesa.png` | La preiscritta accede: il profilo dice che la tessera e' in attesa di attivazione. | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-08 | 1280 |
| 09 | `09-utenti-scheda-tessera-in-attesa.png` | Allo sportello: l'operatore cerca per codice fiscale e apre la scheda con la tessera in attesa. | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-12 | 1280 |
| 10 | `10-utenti-tessera-attivata.png` | Tessera attivata: la scheda mostra la scadenza a dodici mesi. | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-12 | 1280 |
| 11 | `11-utente-registrato-password-nascosta.png` | Registrazione allo sportello (flusso 2a di UC-14): tessera attiva. La password provvisoria, che la pagina mostra una sola volta, e' coperta da «[nascosta]» in questa foto. | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-13 | 1280 |
| 12 | `12-cambio-password-obbligatorio.png` | Primo accesso: la pagina porta al cambio della password, obbligatorio prima di qualunque altra pagina (campi ancora vuoti). | S2 Preiscrizione e attivazione della tessera (UC-13, UC-14, UC-21) | S-18 | 1280 |
| 13 | `13-banco-prestito-pronto.png` | Banco prestiti da tastiera: utente e copia trovati scrivendo i codici e premendo Invio, come con un lettore; scadenza prevista a 30 giorni. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 1280 |
| 14 | `14-banco-prestito-registrato.png` | Prestito registrato: l'avviso dice la data di restituzione, i campi si svuotano e il cursore torna sull'utente. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 1280 |
| 15 | `15-banco-restituzione-pronta.png` | Restituzione da tastiera: il codice della copia porta al prestito aperto, con l'utente. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 1280 |
| 16 | `16-banco-restituzione-registrata.png` | Restituzione registrata: la copia torna disponibile. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 1280 |
| 17 | `17-banco-limite-cinque-prestiti.png` | Regola RB-08: l'utente con cinque prestiti aperti non ne ottiene un sesto; i dati inseriti restano. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 1280 |
| 18 | `18-banco-telefono.png` | Il banco su telefono (375 px) con utente e copia trovati: nessuno scorrimento orizzontale. | S3 Prestito al banco e restituzione (UC-03, UC-04) | S-09 | 375 |
| 19 | `19-miei-prestiti-in-corso.png` | I miei prestiti: il prestito in corso con la scadenza, scritto «Nei tempi». | S4 I propri prestiti e lo storico (UC-05) | S-07 | 1280 |
| 20 | `20-miei-prestiti-storico.png` | Storico delle letture: i prestiti conclusi, dal piu' recente. | S4 I propri prestiti e lo storico (UC-05) | S-07 | 1280 |
| 21 | `21-miei-prestiti-in-ritardo.png` | Un utente con un prestito in ritardo di cinque giorni: avviso giallo, non ancora bloccato (il blocco scatta oltre 15 giorni). | S4 I propri prestiti e lo storico (UC-05) | S-07 | 1280 |
| 22 | `22-spazi-scelta-del-posto.png` | Prenotazione: spazio, giorno, fascia e posto scelti; sotto compare il riepilogo con il pulsante di conferma. | S5 Prenotazione di un posto e annullamento (UC-08, UC-09) | S-05 | 1280 |
| 23 | `23-prenotazioni-confermata.png` | Le mie prenotazioni: la nuova prenotazione e' tra quelle da fare, con il limite entro cui si puo' annullare. | S5 Prenotazione di un posto e annullamento (UC-08, UC-09) | S-06 | 1280 |
| 24 | `24-prenotazioni-conferma-annullamento.png` | Annullamento: la pagina chiede conferma prima di annullare. | S5 Prenotazione di un posto e annullamento (UC-08, UC-09) | S-06 | 1280 |
| 25 | `25-prenotazioni-annullata.png` | Prenotazione annullata: lo stato e' scritto in parole e il posto torna libero. | S5 Prenotazione di un posto e annullamento (UC-08, UC-09) | S-06 | 1280 |
| 26 | `26-spazi-telefono.png` | La prenotazione su telefono (375 px): giorni e fasce a piena larghezza, nessuno scorrimento orizzontale. | S5 Prenotazione di un posto e annullamento (UC-08, UC-09) | S-05 | 375 |
| 27 | `27-checkin-elenco-nella-finestra.png` | Check-in: la prenotazione della fascia in corso e' nella finestra dei quindici minuti; il pulsante e' attivo. | S6 Check-in al banco (UC-10) | S-11 | 1280 |
| 28 | `28-checkin-registrato.png` | Check-in registrato con il server vero: la prenotazione risulta utilizzata. | S6 Check-in al banco (UC-10) | S-11 | 1280 |
| 29 | `29-chiusura-prima-del-job.png` | Prima della chiusura: una prenotazione confermata la cui fascia e' iniziata da piu' di quindici minuti compare come «Scaduto» e non e' piu' registrabile. | S7 Chiusura automatica delle prenotazioni senza check-in (UC-11) | S-11 | 1280 |
| 30 | `30-chiusura-dopo-il-job.png` | Dopo la chiusura: la prenotazione non e' piu' confermata e il posto e' libero. I tempi esatti (hh:15:59 e hh:16:00) sono provati da JobChiusuraTest con ClockDiProva. | S7 Chiusura automatica delle prenotazioni senza check-in (UC-11) | S-11 | 1280 |
| 31 | `31-chiusura-vista-dall-utente.png` | Vista dell'utente: la prenotazione chiusa dal sistema compare tra quelle di oggi come «Mancata presentazione». | S7 Chiusura automatica delle prenotazioni senza check-in (UC-11) | S-06 | 1280 |
| 32 | `32-dashboard-periodo-predefinito.png` | Dashboard sul periodo predefinito (ultimi dodici mesi): sette indicatori, grafici con testo alternativo e tabelle dei valori. | S8 Dashboard con cambio del periodo (UC-20) | S-17 | 1280 |
| 33 | `33-dashboard-periodo-cambiato.png` | Dashboard su un periodo di due anni: gli indicatori e i grafici si ricalcolano. | S8 Dashboard con cambio del periodo (UC-20) | S-17 | 1280 |
| 34 | `34-dashboard-periodo-non-valido.png` | Periodo oltre cinque anni: il server risponde 400 e il messaggio sta sotto il campo; gli indicatori precedenti restano. | S8 Dashboard con cambio del periodo (UC-20) | S-17 | 1280 |
| 35 | `35-dashboard-telefono.png` | La dashboard su telefono (375 px): indicatori in colonna, nessuno scorrimento orizzontale. | S8 Dashboard con cambio del periodo (UC-20) | S-17 | 375 |
| 36 | `36-titoli-scheda-e-copie.png` | Gestione di titoli e copie (bibliotecario): la scheda compilata e l'elenco delle copie; la copia in prestito ha il pulsante «Ritira» fermo con il motivo. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-14 | 1280 |
| 37 | `37-titoli-copia-aggiunta.png` | Una copia aggiunta con il suo codice di inventario. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-14 | 1280 |
| 38 | `38-spazi-gestione-nuovo-spazio.png` | Gestione degli spazi (amministratore): un nuovo spazio creato, accanto ai tre dei dati dimostrativi. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-15 | 1280 |
| 39 | `39-spazi-gestione-nome-doppio.png` | Nome gia' usato (anche con maiuscole diverse): 409 spiegato sotto il campo. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-15 | 1280 |
| 40 | `40-spazi-gestione-telefono.png` | La gestione degli spazi su telefono (375 px) con gli spazi aperti: nessuno scorrimento orizzontale. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-15 | 375 |
| 41 | `41-personale-elenco.png` | Personale e ruoli (amministratore): gli otto account di servizio dei dati dimostrativi; il proprio e' segnato «(tu)». | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-16 | 1280 |
| 42 | `42-personale-account-creato-password-nascosta.png` | Un nuovo account di servizio e' creato: la password provvisoria (mostrata una sola volta) e' coperta da «[nascosta]» in questa foto; l'account risulta con la password da cambiare. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-16 | 1280 |
| 43 | `43-personale-ultimo-amministratore.png` | Regola API-14: l'unico amministratore prova a disattivare il proprio account e riceve il rifiuto con il motivo. | S9 Gestione di titoli, spazi e personale (UC-02, UC-12, UC-19) | S-16 | 1280 |
| 44 | `44-accesso-negato-visitatore.png` | Un visitatore che apre «I miei prestiti» e' mandato alla pagina di accesso. | S10 Accesso negato (RNF-02) | S-01 | 1280 |
| 45 | `45-accesso-negato-utente-403.png` | Un utente che apre il banco prestiti, riservato al personale: pagina «Non hai i permessi» (403), anche se il menu non offre il collegamento. | S10 Accesso negato (RNF-02) | S-09 | 1280 |
| 46 | `46-accesso-negato-bibliotecario-dashboard.png` | Un bibliotecario che apre la dashboard, riservata all'amministratore: pagina «Non hai i permessi» (403). | S10 Accesso negato (RNF-02) | S-17 | 1280 |
