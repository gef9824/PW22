/*
 * S-06 Le mie prenotazioni (UC-09; EP-41, EP-42). «Da fare» = da oggi in poi; «Passate» = gli ultimi 6 mesi fino a ieri.
 * Il pulsante «Annulla» e' disabilitato quando la risposta dice annullabile = false e accanto c'e' il motivo (G-06);
 * la regola resta del server, che risponde comunque 409 se la pagina era rimasta aperta oltre il limite.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var TIPI = { SALA_LETTURA: 'Sala lettura', SALA_STUDIO: 'Sala studio', SALA_GRUPPI: 'Sala per gruppi' };
  var STATI = { CONFERMATA: ['Confermata', 'stato-info'], UTILIZZATA: ['Utilizzata', 'stato-ok'],
    ANNULLATA: ['Annullata', 'stato-neutro'], MANCATA_PRESENTAZIONE: ['Mancata presentazione', 'stato-err'] };
  var DIMENSIONE = 20;
  var oggi = null;
  var liste = {
    daFare: { zona: 'da-fare', vuoto: 'da-fare-vuoto', altre: 'altre-da-fare', pagina: 0, url: null },
    passate: { zona: 'passate', vuoto: 'passate-vuoto', altre: 'altre-passate', pagina: 0, url: null }
  };

  function ultimoIstanteAnnullabile(limite) {
    // limiteAnnullamento e' il primo istante rifiutato (per le 10:00 e' 08:01:00): si scrive l'ultimo minuto ammesso
    var minuti = Number(limite.substring(11, 13)) * 60 + Number(limite.substring(14, 16)) - 1;
    var h = Math.floor(minuti / 60), m = minuti % 60;
    return String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0');
  }

  function scheda(p) {
    var fineOra = String(Number(B.ora(p.inizioFascia).substring(0, 2)) + 1).padStart(2, '0') + ':00';
    var stato = STATI[p.stato] || [p.stato, 'stato-neutro'];
    var corpo = [
      B.el('h3', { classe: 'h6 mb-1', testo: p.risorsa.spazio.nome + ' – posto ' + p.risorsa.codice }),
      B.el('p', { classe: 'mb-1', testo: B.dataEstesa(p.inizioFascia) + ', ' + B.ora(p.inizioFascia) + ' – ' + fineOra
        + ' (' + (TIPI[p.risorsa.spazio.tipo] || p.risorsa.spazio.tipo) + ')' }),
      B.el('span', { classe: 'stato ' + stato[1], testo: stato[0] })
    ];
    if (p.stato === 'CONFERMATA') {
      var riga = B.el('div', { classe: 'mt-2 d-flex flex-wrap align-items-center gap-2' });
      var annulla = B.el('button', { type: 'button', classe: 'btn btn-outline-danger btn-sm', testo: 'Annulla', disabled: !p.annullabile,
        attr: { 'aria-describedby': 'motivo-' + p.id } });
      var motivo = B.el('span', { classe: 'form-text m-0', attr: { id: 'motivo-' + p.id },
        testo: p.annullabile
          ? 'Annullabile fino alle ' + ultimoIstanteAnnullabile(p.limiteAnnullamento) + ' del ' + B.data(p.limiteAnnullamento)
          : 'Non più annullabile: il limite era le ' + ultimoIstanteAnnullabile(p.limiteAnnullamento) + ' del ' + B.data(p.limiteAnnullamento) });
      riga.appendChild(annulla);
      riga.appendChild(motivo);
      annulla.addEventListener('click', function () { chiediConferma(riga, p); });
      corpo.push(riga);
    }
    return B.el('article', { classe: 'titolo-card' }, corpo);
  }

  /** Conferma nella pagina (nessuna finestra del browser): «Sì, annulla» e «No». */
  function chiediConferma(riga, p) {
    B.vuota(riga);
    var si = B.el('button', { type: 'button', classe: 'btn btn-danger btn-sm', testo: 'Sì, annulla la prenotazione' });
    var no = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm', testo: 'No, la tengo' });
    riga.appendChild(B.el('span', { classe: 'fw-semibold', testo: 'Annullare la prenotazione?' }));
    riga.appendChild(si);
    riga.appendChild(no);
    si.focus();
    no.addEventListener('click', function () { caricaTutto(); });
    si.addEventListener('click', function () {
      B.disabilita(si, true);
      B.chiama('POST', '/api/v1/prenotazioni/' + p.id + '/annullamento').then(function (r) {
        if (r.ok) {
          B.avviso('ok', 'Prenotazione annullata.');
        } else if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        caricaTutto();
      }).catch(function () {
        B.avviso('err', 'Il server non risponde. Riprova tra poco.');
        caricaTutto();
      });
    });
  }

  function carica(chiave, aggiungi) {
    var l = liste[chiave];
    if (!aggiungi) {
      l.pagina = 0;
    }
    return B.chiama('GET', l.url + '&pagina=' + l.pagina + '&dimensione=' + DIMENSIONE).then(function (r) {
      var zona = document.getElementById(l.zona);
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      if (!aggiungi) {
        B.vuota(zona);
      }
      r.dati.contenuto.forEach(function (p) { zona.appendChild(scheda(p)); });
      document.getElementById(l.vuoto).classList.toggle('d-none', r.dati.totaleElementi > 0);
      document.getElementById(l.altre).classList.toggle('d-none', l.pagina + 1 >= r.dati.totalePagine);
    });
  }

  function caricaTutto() {
    return Promise.all([carica('daFare', false), carica('passate', false)]);
  }

  ['daFare', 'passate'].forEach(function (chiave) {
    document.getElementById(liste[chiave].altre).addEventListener('click', function () {
      liste[chiave].pagina++;
      carica(chiave, true);
    });
  });

  // la data di oggi viene dal server (intestazione Date), non dall'orologio del computer
  B.chiama('GET', '/api/v1/me/prenotazioni?dimensione=1').then(function (r) {
    if (!r.ok) {
      if (!B.gestisciComune(r)) {
        B.avviso('err', B.messaggioErrore(r));
      }
      return;
    }
    oggi = r.dataServer || new Date().toLocaleDateString('sv-SE');
    liste.daFare.url = '/api/v1/me/prenotazioni?da=' + oggi;
    liste.passate.url = '/api/v1/me/prenotazioni?da=' + B.piuGiorni(oggi, -180) + '&a=' + B.piuGiorni(oggi, -1);
    if (new URLSearchParams(window.location.search).has('confermata')) {
      B.avviso('ok', 'Prenotazione confermata. Ti aspettiamo: il check-in si registra allo sportello all\'inizio della fascia.');
    }
    return caricaTutto();
  }).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
