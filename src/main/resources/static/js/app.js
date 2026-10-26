/*
 * Biblioteca Civica - funzioni comuni a tutte le pagine (JavaScript nativo, nessuna libreria).
 * Chiamate alle API con fetch: il cookie del token viaggia da solo (HttpOnly), il token CSRF si legge dal cookie
 * XSRF-TOKEN e si rinvia in X-XSRF-TOKEN su ogni POST e PUT (A-03). Gestione degli errori come in 2.5 (G-05):
 * 400 sotto i campi; 401 alla pagina di accesso; 403 CAMBIO_PASSWORD_RICHIESTO alla pagina del cambio password;
 * 409 e 403 ACCESSO_NEGATO in un avviso in alto, senza cancellare quanto digitato.
 */
(function () {
  'use strict';

  function cookie(nome) {
    var prefisso = nome + '=';
    var voci = document.cookie ? document.cookie.split('; ') : [];
    for (var i = 0; i < voci.length; i++) {
      if (voci[i].indexOf(prefisso) === 0) {
        return decodeURIComponent(voci[i].substring(prefisso.length));
      }
    }
    return null;
  }

  /** Percorsi base delle API usati dalle pagine (B.URL): le parti variabili (identificativo, parametri) le aggiunge chi chiama. */
  var PERCORSI = {
    titoli: '/api/v1/titoli',
    generi: '/api/v1/generi',
    autori: '/api/v1/autori',
    copie: '/api/v1/copie',
    utenti: '/api/v1/utenti',
    personale: '/api/v1/personale',
    prestiti: '/api/v1/prestiti',
    prenotazioni: '/api/v1/prenotazioni',
    spazi: '/api/v1/spazi',
    risorse: '/api/v1/risorse',
    disponibilita: '/api/v1/disponibilita',
    report: '/api/v1/report',
    preiscrizioni: '/api/v1/preiscrizioni',
    mePrenotazioni: '/api/v1/me/prenotazioni',
    mePrestiti: '/api/v1/me/prestiti',
    meProfilo: '/api/v1/me/profilo',
    sessione: '/api/v1/autenticazione/sessione',
    accesso: '/api/v1/autenticazione/accesso',
    uscita: '/api/v1/autenticazione/uscita',
    password: '/api/v1/autenticazione/password'
  };

  /** Data di oggi del server (AAAA-MM-GG, ora di Roma) ricavata dall'intestazione Date della risposta; null se manca. */
  function dataDelServer(intestazione) {
    var d = intestazione ? new Date(intestazione) : null;
    if (!d || isNaN(d.getTime())) {
      return null;
    }
    return d.toLocaleDateString('sv-SE', { timeZone: 'Europe/Rome' });
  }

  /** Chiama le API. Restituisce { ok, stato, dati } dove dati e' il JSON della risposta (o null). */
  function chiama(metodo, url, corpo) {
    var intestazioni = { 'Accept': 'application/json' };
    if (corpo !== undefined) {
      intestazioni['Content-Type'] = 'application/json';
    }
    // identificativo della richiesta per i log del server; fuori da HTTPS e localhost randomUUID non c'e': ne crea uno il server
    if (window.crypto && typeof window.crypto.randomUUID === 'function') {
      intestazioni['X-Request-Id'] = window.crypto.randomUUID();
    }
    if (metodo !== 'GET') {
      var token = cookie('XSRF-TOKEN');
      if (token) {
        intestazioni['X-XSRF-TOKEN'] = token;
      }
    }
    return fetch(url, {
      method: metodo,
      headers: intestazioni,
      body: corpo === undefined ? undefined : JSON.stringify(corpo),
      credentials: 'same-origin'
    }).then(function (risposta) {
      return risposta.text().then(function (testo) {
        var dati = null;
        if (testo) {
          try { dati = JSON.parse(testo); } catch (e) { dati = null; }
        }
        var intestazioneData = risposta.headers.get('Date');
        var dataServer = intestazioneData ? new Date(intestazioneData) : null;
        var valida = dataServer && !isNaN(dataServer.getTime());
        return { ok: risposta.ok, stato: risposta.status, dati: dati, dataServer: dataDelServer(intestazioneData),
          // istante del server (ora di Roma, AAAA-MM-GGThh:mm:ss) e scarto rispetto all'orologio del browser, solo per le anteprime
          istanteServer: valida ? dataServer.toLocaleString('sv-SE', { timeZone: 'Europe/Rome', hour12: false }).replace(' ', 'T') : null,
          scartoMs: valida ? dataServer.getTime() - Date.now() : 0 };
      });
    });
  }

  /** Comportamenti comuni (G-05). Restituisce true se ha gia' gestito la risposta (con un reindirizzamento). */
  function gestisciComune(risposta) {
    var codice = risposta.dati && risposta.dati.codice;
    if (risposta.stato === 401 && codice === 'NON_AUTENTICATO') {
      window.location.href = '/accesso?scaduta';
      return true;
    }
    if (risposta.stato === 403 && codice === 'CAMBIO_PASSWORD_RICHIESTO') {
      if (window.location.pathname !== '/password') {
        window.location.href = '/password';
        return true;
      }
    }
    return false;
  }

  /** Elemento della pagina per id (scorciatoia di document.getElementById, non e' una libreria). */
  function $(id) {
    return document.getElementById(id);
  }

  /**
   * Elenco a pagine con pulsante «altri»: opzioni url(pagina), zona, altri, riga(elemento), vuoto (id, opzionale), errore(risposta),
   * dopo(risposta, aggiungi) e fallimento() (opzionali). Restituisce carica(aggiungi): false riparte dalla prima pagina.
   */
  function elencoPaginato(opzioni) {
    var pagina = 0;
    function carica(aggiungi) {
      if (!aggiungi) {
        pagina = 0;
      }
      var promessa = chiama('GET', opzioni.url(pagina)).then(function (r) {
        if (!r.ok) {
          if (!gestisciComune(r)) {
            if (opzioni.errore) {
              opzioni.errore(r);
            } else {
              avviso('err', messaggioErrore(r));
            }
          }
          return;
        }
        var zona = $(opzioni.zona);
        if (!aggiungi) {
          vuota(zona);
        }
        r.dati.contenuto.forEach(function (elemento) { zona.appendChild(opzioni.riga(elemento)); });
        if (opzioni.vuoto) {
          $(opzioni.vuoto).classList.toggle('d-none', r.dati.totaleElementi > 0);
        }
        $(opzioni.altri).classList.toggle('d-none', pagina + 1 >= r.dati.totalePagine);
        if (opzioni.dopo) {
          opzioni.dopo(r, aggiungi);
        }
      });
      return opzioni.fallimento ? promessa.catch(opzioni.fallimento) : promessa;
    }
    $(opzioni.altri).addEventListener('click', function () { pagina++; carica(true); });
    return carica;
  }

  function pulisciErrori(modulo) {
    var campi = modulo.querySelectorAll('.is-invalid');
    for (var i = 0; i < campi.length; i++) {
      campi[i].classList.remove('is-invalid');
      campi[i].removeAttribute('aria-invalid');
    }
    var messaggi = modulo.querySelectorAll('.invalid-feedback[data-errore]');
    for (var j = 0; j < messaggi.length; j++) {
      messaggi[j].parentNode.removeChild(messaggi[j]);
    }
  }

  /** Mostra il messaggio sotto un campo, legato al campo con aria-describedby. */
  function erroreSulCampo(modulo, nomeCampo, messaggio) {
    // il nome arriva dal server e puo' essere un nome di elenco (autoreIds[0]): non e' un selettore CSS valido, si cerca per id
    var campo = document.getElementById(nomeCampo);
    if (!campo || !modulo.contains(campo)) {
      return false;
    }
    campo.classList.add('is-invalid');
    campo.setAttribute('aria-invalid', 'true');
    var id = nomeCampo + '-errore';
    var blocco = document.getElementById(id);
    if (!blocco) {
      blocco = document.createElement('div');
      blocco.className = 'invalid-feedback';
      blocco.id = id;
      blocco.setAttribute('data-errore', 'true');
      campo.parentNode.appendChild(blocco);
    }
    blocco.textContent = messaggio;
    var descrizione = campo.getAttribute('aria-describedby');
    if (!descrizione || descrizione.split(' ').indexOf(id) < 0) {
      campo.setAttribute('aria-describedby', descrizione ? descrizione + ' ' + id : id);
    }
    return true;
  }

  /** Avviso in alto (role="alert"). tipo: 'err', 'warn', 'ok', 'info2'. */
  function avviso(tipo, testo) {
    var banner = document.getElementById('banner');
    if (!banner) {
      return;
    }
    banner.className = 'alert alert-' + tipo;
    banner.textContent = testo;
    banner.setAttribute('role', tipo === 'ok' ? 'status' : 'alert');
  }

  function nascondiAvviso() {
    var banner = document.getElementById('banner');
    if (banner) {
      banner.className = 'alert d-none';
      banner.textContent = '';
    }
  }

  /** Messaggio comprensibile per una risposta di errore: quello del server se c'e' (CONFLITTO_DI_CONCORRENZA dice di riprovare), altrimenti uno per stato. */
  function messaggioErrore(risposta) {
    var errore = risposta.dati || {};
    if (errore.messaggio) {
      return errore.messaggio;
    }
    switch (risposta.stato) {
      case 401: return 'La sessione è scaduta. Accedi di nuovo.';
      case 403: return 'Non hai i permessi per questa operazione.';
      case 404: return "L'elemento cercato non esiste.";
      case 409: return "L'operazione non è possibile in questo momento. Riprova.";
      default: return risposta.stato >= 500 ? 'Il servizio ha avuto un problema. Riprova tra poco.' : 'Operazione non riuscita. Riprova.';
    }
  }

  /** Mostra un errore delle API: 400 sotto i campi, gli altri nell'avviso. Restituisce i campi non trovati. */
  function mostraErrore(modulo, risposta) {
    var errore = risposta.dati || {};
    if (risposta.stato === 400 && errore.campi && errore.campi.length) {
      var fuori = [];
      errore.campi.forEach(function (c) {
        if (!erroreSulCampo(modulo, c.campo, c.messaggio)) {
          fuori.push(c.messaggio);
        }
      });
      avviso('err', fuori.length ? fuori.join(' ') : 'Controlla i campi evidenziati.');
      var primo = modulo.querySelector('.is-invalid');
      if (primo) {
        primo.focus();
      }
      return;
    }
    if (risposta.stato === 403 && errore.codice === 'ACCESSO_NEGATO') {
      avviso('err', 'Non hai i permessi per questa operazione.');
      return;
    }
    avviso('err', messaggioErrore(risposta));
  }

  function valori(modulo) {
    var dati = {};
    var elementi = modulo.querySelectorAll('input[name], select[name], textarea[name]');
    for (var i = 0; i < elementi.length; i++) {
      dati[elementi[i].name] = elementi[i].value;
    }
    return dati;
  }

  function paginaIniziale(ruoli) {
    if (ruoli.indexOf('OPERATORE') >= 0 || ruoli.indexOf('BIBLIOTECARIO') >= 0) {
      return '/prestiti/registra';
    }
    if (ruoli.indexOf('AMMINISTRATORE') >= 0) {
      return '/dashboard';
    }
    return '/catalogo';
  }

  /** Proprieta' DOM assegnabili da el(): tutto il resto e' rifiutato (niente HTML da stringa, gestori di eventi, stili, sorgenti esterne). */
  var PROPRIETA = ['type', 'value', 'disabled', 'href', 'id', 'name', 'title', 'htmlFor', 'checked', 'min', 'max', 'maxLength',
    'placeholder', 'autocomplete', 'scope', 'rows', 'colSpan', 'tabIndex', 'required', 'readOnly', 'hidden', 'inputMode'];
  var ATTRIBUTI = /^(aria-[a-z]+|data-[a-z-]+|role|id|for|type|name|scope|tabindex|autocomplete|maxlength|inputmode|title|min|max|href|required|disabled|novalidate)$/;

  /** Un collegamento e' ammesso solo se interno (inizia con / ma non con //) o se e' un numero. */
  function hrefAmmesso(valore) {
    var v = String(valore);
    return /^\/(?!\/)/.test(v) || /^[0-9]+$/.test(v);
  }

  /**
   * Crea un elemento. Il testo va con 'testo' (textContent, mai HTML), la classe con 'classe', gli attributi con 'attr'.
   * Le altre proprieta' devono stare nell'elenco PROPRIETA e gli attributi in ATTRIBUTI; href solo interno o numerico.
   * Qualunque altra cosa lancia un errore: un dato del server non puo' diventare codice o un indirizzo esterno.
   */
  function el(nome, proprieta, figli) {
    var e = document.createElement(nome);
    var p = proprieta || {};
    Object.keys(p).forEach(function (k) {
      if (k === 'attr') {
        Object.keys(p.attr).forEach(function (a) {
          if (!ATTRIBUTI.test(a)) {
            throw new Error('attributo non ammesso: ' + a);
          }
          if (a === 'href' && !hrefAmmesso(p.attr[a])) {
            throw new Error('href non ammesso');
          }
          e.setAttribute(a, p.attr[a]);
        });
      } else if (k === 'testo') {
        e.textContent = p.testo;
      } else if (k === 'classe') {
        e.className = p.classe;
      } else if (PROPRIETA.indexOf(k) >= 0) {
        if (k === 'href' && !hrefAmmesso(p.href)) {
          throw new Error('href non ammesso');
        }
        e[k] = p[k];
      } else {
        throw new Error('proprieta non ammessa: ' + k);
      }
    });
    (figli || []).forEach(function (f) {
      e.appendChild(typeof f === 'string' ? document.createTextNode(f) : f);
    });
    return e;
  }

  function vuota(nodo) {
    while (nodo.firstChild) {
      nodo.removeChild(nodo.firstChild);
    }
  }

  var MESI_LUNGHI = ['gennaio', 'febbraio', 'marzo', 'aprile', 'maggio', 'giugno', 'luglio', 'agosto', 'settembre', 'ottobre', 'novembre', 'dicembre'];
  var GIORNI = ['domenica', 'lunedì', 'martedì', 'mercoledì', 'giovedì', 'venerdì', 'sabato'];

  /** AAAA-MM-GG (o AAAA-MM-GGThh:mm:ss) -> gg/mm/aaaa. */
  function data(iso) {
    if (!iso) { return ''; }
    var p = iso.substring(0, 10).split('-');
    return p[2] + '/' + p[1] + '/' + p[0];
  }

  /** Data in lettere: «lunedì 12 ottobre». Il giorno della settimana si ricava dalla data, senza fuso. */
  function dataEstesa(iso) {
    var p = iso.substring(0, 10).split('-').map(Number);
    var d = new Date(Date.UTC(p[0], p[1] - 1, p[2]));
    return GIORNI[d.getUTCDay()] + ' ' + p[2] + ' ' + MESI_LUNGHI[p[1] - 1];
  }

  /** hh:mm di un istante AAAA-MM-GGThh:mm:ss. */
  function ora(iso) {
    return iso.substring(11, 16);
  }

  /** Aggiunge giorni a una data AAAA-MM-GG (solo per elencare i giorni di un calendario). */
  function piuGiorni(iso, n) {
    var p = iso.split('-').map(Number);
    return new Date(Date.UTC(p[0], p[1] - 1, p[2] + n)).toISOString().substring(0, 10);
  }

  function intero(n) {
    return Number(n).toLocaleString('it-IT');
  }

  function disabilita(pulsante, disabilitato) {
    if (pulsante) {
      pulsante.disabled = disabilitato;
    }
  }

  /** Annuncio per chi usa un lettore di schermo (area role=status, nascosta alla vista). Solo testo, mai HTML. */
  function annuncia(testo) {
    var area = document.getElementById('annunci');
    if (!area) {
      area = document.createElement('div');
      area.id = 'annunci';
      area.className = 'visually-hidden';
      area.setAttribute('role', 'status');
      area.setAttribute('aria-live', 'polite');
      document.body.appendChild(area);
    }
    area.textContent = '';
    // il cambio di testo in due tempi fa leggere anche due messaggi uguali di seguito
    window.setTimeout(function () { area.textContent = testo; }, 30);
  }

  window.Biblioteca = {
    $: $,
    URL: PERCORSI,
    chiama: chiama,
    elencoPaginato: elencoPaginato,
    gestisciComune: gestisciComune,
    pulisciErrori: pulisciErrori,
    erroreSulCampo: erroreSulCampo,
    avviso: avviso,
    nascondiAvviso: nascondiAvviso,
    mostraErrore: mostraErrore,
    valori: valori,
    paginaIniziale: paginaIniziale,
    messaggioErrore: messaggioErrore,
    el: el,
    vuota: vuota,
    data: data,
    dataEstesa: dataEstesa,
    ora: ora,
    piuGiorni: piuGiorni,
    intero: intero,
    disabilita: disabilita,
    annuncia: annuncia
  };

  // Menu: nome della persona (EP-04) e pulsante Esci (EP-02)
  document.addEventListener('DOMContentLoaded', function () {
    var nome = document.getElementById('sessione-nome');
    if (nome) {
      chiama('GET', PERCORSI.sessione).then(function (r) {
        if (r.ok && r.dati) {
          nome.textContent = r.dati.nome + ' ' + r.dati.cognome;
        } else {
          gestisciComune(r);
        }
      });
    }
    var esci = document.getElementById('esci');
    if (esci) {
      esci.addEventListener('click', function () {
        disabilita(esci, true);
        chiama('POST', PERCORSI.uscita).then(function () {
          window.location.href = '/accesso';
        });
      });
    }
  });
})();
