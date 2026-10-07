/*
 * S-11 Check-in delle prenotazioni (UC-10; EP-43, EP-44, EP-37). La colonna «Situazione» dice quando si apre e si chiude il
 * check-in, con l'ora del server (intestazione Date) e non quella del computer: e' solo un aiuto (G-06), la decisione e' del
 * server, che risponde 409 CHECKIN_NON_ANCORA_APERTO o CHECKIN_SCADUTO se il browser si sbaglia. Dopo ogni 409 si ricarica
 * l'elenco. Mentre la richiesta e' in corso il pulsante e' disabilitato.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 50;
  var MINUTI_DI_CHECK_IN = 16; // solo per la scritta «ancora per N minuti»: il limite vero e' del server (RB-19)
  var scarto = 0;              // differenza fra l'orologio del server e quello del browser
  var oggi = null;
  var pagina = 0;
  var inCorso = false;

  function adesso() {
    return new Date(Date.now() + scarto).toLocaleString('sv-SE', { timeZone: 'Europe/Rome', hour12: false }).replace(' ', 'T');
  }

  function minuti(iso) {
    // minuti dall'inizio del giorno 0 di un istante AAAA-MM-GGThh:mm:ss, senza fuso (solo per sottrarre due istanti)
    var p = iso.split(/[-T:]/).map(Number);
    return Date.UTC(p[0], p[1] - 1, p[2], p[3], p[4]) / 60000;
  }

  /** Testo e stato del pulsante di una riga, dall'istante del server. Restituisce [testo, attivo]. */
  function situazione(inizioFascia) {
    var ora = adesso();
    var diff = minuti(ora) - minuti(inizioFascia); // minuti passati dall'inizio
    if (diff < 0) {
      return [inizioFascia.substring(0, 10) === ora.substring(0, 10)
        ? 'Apre alle ' + B.ora(inizioFascia)
        : 'Apre il ' + B.data(inizioFascia) + ' alle ' + B.ora(inizioFascia), false];
    }
    if (diff < MINUTI_DI_CHECK_IN) {
      var resto = MINUTI_DI_CHECK_IN - diff;
      return ['Aperto: ancora per ' + resto + (resto === 1 ? ' minuto' : ' minuti'), true];
    }
    return ['Scaduto: il check-in non è più possibile', false];
  }

  function riga(p) {
    var s = situazione(p.inizioFascia);
    var fine = String(Number(B.ora(p.inizioFascia).substring(0, 2)) + 1).padStart(2, '0') + ':00';
    var bottone = B.el('button', { type: 'button', classe: 'btn btn-primary btn-sm', testo: 'Registra il check-in', disabled: !s[1],
      attr: { 'aria-describedby': 'sit-' + p.id, 'data-prenotazione': String(p.id) } });
    bottone.addEventListener('click', function () { registra(p, bottone); });
    return B.el('tr', {}, [
      B.el('td', { testo: B.ora(p.inizioFascia) + ' – ' + fine, attr: { 'data-label': 'Fascia' } }),
      B.el('td', { testo: p.risorsa.spazio.nome + ' · ' + p.risorsa.codice, attr: { 'data-label': 'Risorsa' } }),
      B.el('td', { testo: p.utente.nome + ' ' + p.utente.cognome, attr: { 'data-label': 'Utente' } }),
      B.el('td', { testo: s[0], attr: { 'data-label': 'Situazione', id: 'sit-' + p.id, 'data-inizio': p.inizioFascia } }),
      B.el('td', { classe: 'azioni' }, [bottone])
    ]);
  }

  function registra(p, bottone) {
    if (inCorso) {
      return;
    }
    inCorso = true;
    B.nascondiAvviso();
    B.disabilita(bottone, true);
    B.chiama('POST', '/api/v1/prenotazioni/' + p.id + '/check-in').then(function (r) {
      inCorso = false;
      if (r.ok) {
        B.avviso('ok', 'Check-in registrato: ' + p.utente.nome + ' ' + p.utente.cognome + ', ' + p.risorsa.spazio.nome + ' ' + p.risorsa.codice + '.');
        B.annuncia('Check-in registrato.');
      } else if (!B.gestisciComune(r)) {
        B.avviso('err', B.messaggioErrore(r));
        B.annuncia(B.messaggioErrore(r));
      } else {
        return;
      }
      return carica(false); // dopo l'esito, riuscito o no, l'elenco si ricarica: la riga sparisce o cambia situazione
    }).catch(function () {
      inCorso = false;
      B.disabilita(bottone, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  function aggiornaSituazioni() {
    Array.prototype.forEach.call(document.querySelectorAll('#righe td[data-inizio]'), function (td) {
      var s = situazione(td.getAttribute('data-inizio'));
      td.textContent = s[0];
      var b = td.parentNode.querySelector('button');
      if (b && !inCorso) {
        b.disabled = !s[1];
      }
    });
  }

  function carica(aggiungi) {
    if (!aggiungi) {
      pagina = 0;
    }
    var q = 'data=' + encodeURIComponent(document.getElementById('giorno').value || oggi) + '&pagina=' + pagina + '&dimensione=' + DIMENSIONE;
    var spazio = document.getElementById('spazio').value;
    if (spazio) {
      q += '&spazioId=' + encodeURIComponent(spazio);
    }
    return B.chiama('GET', '/api/v1/prenotazioni?' + q).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.mostraErrore(document.getElementById('form-filtri'), r);
        }
        return;
      }
      scarto = r.scartoMs || scarto;
      var corpo = document.getElementById('righe');
      if (!aggiungi) {
        B.vuota(corpo);
      }
      r.dati.contenuto.forEach(function (p) { corpo.appendChild(riga(p)); });
      document.getElementById('vuoto').classList.toggle('d-none', r.dati.totaleElementi > 0);
      document.getElementById('conteggio').textContent = r.dati.totaleElementi + (r.dati.totaleElementi === 1 ? ' prenotazione' : ' prenotazioni');
      document.getElementById('altre').classList.toggle('d-none', pagina + 1 >= r.dati.totalePagine);
    });
  }

  document.getElementById('form-filtri').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    carica(false).catch(function () { B.avviso('err', 'Il server non risponde. Riprova tra poco.'); });
  });
  document.getElementById('altre').addEventListener('click', function () { pagina++; carica(true); });

  Promise.all([B.chiama('GET', '/api/v1/spazi')]).then(function (r) {
    if (!r[0].ok) {
      B.gestisciComune(r[0]);
      return;
    }
    scarto = r[0].scartoMs;
    oggi = r[0].dataServer;
    document.getElementById('giorno').value = oggi;
    r[0].dati.forEach(function (s) {
      document.getElementById('spazio').appendChild(B.el('option', { value: String(s.id), testo: s.nome }));
    });
    window.setInterval(aggiornaSituazioni, 15000);
    return carica(false);
  }).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
