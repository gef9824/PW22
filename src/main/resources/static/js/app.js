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
        return { ok: risposta.ok, stato: risposta.status, dati: dati, dataServer: dataDelServer(risposta.headers.get('Date')) };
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
    var campo = modulo.querySelector('#' + nomeCampo);
    if (!campo) {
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

  /** Crea un elemento: proprieta' semplici (testo con textContent, mai HTML), attributi con la chiave 'attr', figli nodi o testi. */
  function el(nome, proprieta, figli) {
    var e = document.createElement(nome);
    var p = proprieta || {};
    Object.keys(p).forEach(function (k) {
      if (k === 'attr') {
        Object.keys(p.attr).forEach(function (a) { e.setAttribute(a, p.attr[a]); });
      } else if (k === 'testo') {
        e.textContent = p.testo;
      } else if (k === 'classe') {
        e.className = p.classe;
      } else {
        e[k] = p[k];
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

  window.Biblioteca = {
    chiama: chiama,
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
    disabilita: disabilita
  };

  // Menu: nome della persona (EP-04) e pulsante Esci (EP-02)
  document.addEventListener('DOMContentLoaded', function () {
    var nome = document.getElementById('sessione-nome');
    if (nome) {
      chiama('GET', '/api/v1/autenticazione/sessione').then(function (r) {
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
        chiama('POST', '/api/v1/autenticazione/uscita').then(function () {
          window.location.href = '/accesso';
        });
      });
    }
  });
})();
