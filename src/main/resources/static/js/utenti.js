/*
 * S-12 Utenti: ricerca e scheda (UC-14, UC-15, UC-16; EP-06, EP-07, EP-10, EP-11). L'elenco mostra solo il necessario per
 * riconoscere la persona (nome, ultime 4 del codice fiscale, tessera); la scheda, aperta di proposito, aggiunge i dati
 * che servono al banco. Il testo cercato non va mai nell'indirizzo della pagina (che non conserva dati personali) ne' nei
 * messaggi d'errore. Attivazione e rinnovo chiedono conferma nella pagina e disabilitano il pulsante mentre la richiesta e' in corso.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 20;
  var pagina = 0;
  var ultimaRicerca = '';
  var aperto = null;
  var oggi = null;
  var inCorso = false;

  function $(id) {
    return document.getElementById(id);
  }

  function situazione(t) {
    switch (t.situazione) {
      case 'VALIDA': return ['Valida fino al ' + B.data(t.dataScadenza), 'stato-ok', 'valida'];
      case 'SCADUTA': return ['Scaduta il ' + B.data(t.dataScadenza), 'stato-err', 'scaduta'];
      case 'IN_ATTESA': return ['In attesa di attivazione', 'stato-warn', 'attesa'];
      default: return ['Nessuna tessera', 'stato-neutro', ''];
    }
  }

  /** Aggiunge 12 mesi a una data AAAA-MM-GG (un 29 febbraio diventa 28, come DATE_ADD di MySQL). Solo per l'anteprima. */
  function piuUnAnno(iso) {
    var p = iso.split('-').map(Number);
    var giorno = p[1] === 2 && p[2] === 29 ? 28 : p[2];
    return (p[0] + 1) + '-' + String(p[1]).padStart(2, '0') + '-' + String(giorno).padStart(2, '0');
  }

  function riga(u) {
    var s = situazione(u.tessera);
    var apri = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm', testo: 'Apri',
      attr: { 'aria-label': 'Apri la scheda di ' + u.nome + ' ' + u.cognome } });
    apri.addEventListener('click', function () { apriScheda(u.id); });
    return B.el('tr', {}, [
      B.el('td', { testo: u.nome + ' ' + u.cognome, attr: { 'data-label': 'Nome' } }),
      B.el('td', { testo: '…' + u.codiceFiscale.slice(-4), attr: { 'data-label': 'Codice fiscale' } }),
      B.el('td', { attr: { 'data-label': 'Tessera' } }, [B.el('span', { classe: 'stato ' + s[1], testo: s[0] })]),
      B.el('td', { classe: 'azioni' }, [apri])
    ]);
  }

  function cerca(aggiungi) {
    if (!aggiungi) {
      pagina = 0;
    }
    return B.chiama('GET', '/api/v1/utenti?q=' + encodeURIComponent(ultimaRicerca) + '&pagina=' + pagina + '&dimensione=' + DIMENSIONE).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          if (r.stato === 400) {
            B.erroreSulCampo($('form-ricerca'), 'q', 'Scrivi almeno 2 caratteri: il codice fiscale, l\x27email o l\x27inizio del cognome.');
          } else {
            B.avviso('err', B.messaggioErrore(r));
          }
        }
        return;
      }
      var corpo = $('righe');
      if (!aggiungi) {
        B.vuota(corpo);
      }
      r.dati.contenuto.forEach(function (u) { corpo.appendChild(riga(u)); });
      var n = r.dati.totaleElementi;
      $('conteggio').textContent = n === 0 ? 'Nessun utente trovato' : n + (n === 1 ? ' utente trovato' : ' utenti trovati');
      $('tabella').classList.toggle('d-none', n === 0);
      $('altri').classList.toggle('d-none', pagina + 1 >= r.dati.totalePagine);
      if (!aggiungi && n > 0) {
        $('righe').querySelector('button').focus();
      }
    });
  }

  function mostraTessera(t) {
    var s = situazione(t);
    var stato = $('t-stato');
    stato.textContent = s[0];
    stato.className = 'stato ' + s[1];
    var card = $('tessera');
    card.classList.remove('valida', 'scaduta', 'attesa');
    if (s[2]) {
      card.classList.add(s[2]);
    }
    $('t-testo').textContent = t.dataPrimaAttivazione ? 'Iscritto dal ' + B.data(t.dataPrimaAttivazione) + '.' : 'Non ancora attivata.';
    var azione = $('t-azione');
    B.vuota(azione);
    $('t-anteprima').textContent = '';
    var rinnovo = t.situazione === 'VALIDA' || t.situazione === 'SCADUTA';
    if (rinnovo && oggi) {
      // C-07: se e' valida i giorni residui si sommano (nuova scadenza = scadenza + 12 mesi), se e' scaduta si riparte da oggi
      var nuova = t.situazione === 'VALIDA' ? piuUnAnno(t.dataScadenza) : piuUnAnno(oggi);
      $('t-anteprima').textContent = 'Anteprima della nuova scadenza: ' + B.data(nuova) + ' (vale la data scritta dalla risposta).';
    }
    var bottone = B.el('button', { type: 'button', classe: 'btn btn-primary', testo: rinnovo ? 'Rinnova la tessera' : 'Attiva la tessera' });
    bottone.addEventListener('click', function () { chiediConferma(azione, rinnovo, bottone); });
    azione.appendChild(bottone);
  }

  /** Conferma nella pagina (nessuna finestra del browser). */
  function chiediConferma(azione, rinnovo, bottone) {
    B.vuota(azione);
    var si = B.el('button', { type: 'button', classe: 'btn btn-primary', testo: rinnovo ? 'Sì, rinnova' : 'Sì, attiva' });
    var no = B.el('button', { type: 'button', classe: 'btn btn-outline-primary ms-2', testo: 'No' });
    azione.appendChild(B.el('span', { classe: 'fw-semibold me-2', testo: rinnovo ? 'Rinnovare la tessera?' : 'Attivare la tessera?' }));
    azione.appendChild(si);
    azione.appendChild(no);
    si.focus();
    no.addEventListener('click', function () { mostraTessera(aperto.tessera); $('t-azione').querySelector('button').focus(); });
    si.addEventListener('click', function () {
      if (inCorso) {
        return;
      }
      inCorso = true;
      B.disabilita(si, true);
      B.disabilita(no, true);
      B.nascondiAvviso();
      var percorso = '/api/v1/utenti/' + aperto.id + '/tessera/' + (rinnovo ? 'rinnovo' : 'attivazione');
      B.chiama('POST', percorso).then(function (r) {
        inCorso = false;
        if (r.ok) {
          aperto.tessera = r.dati;
          B.avviso('ok', rinnovo ? 'Tessera rinnovata: ora scade il ' + B.data(r.dati.dataScadenza) + '.'
            : 'Tessera attivata: vale fino al ' + B.data(r.dati.dataScadenza) + '.');
          B.annuncia(rinnovo ? 'Tessera rinnovata.' : 'Tessera attivata.');
          mostraTessera(r.dati);
          aggiornaElenco();
          return;
        }
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
          B.annuncia(B.messaggioErrore(r));
          // la situazione e' cambiata (un altro operatore, un'altra scheda aperta): si rilegge
          apriScheda(aperto.id);
        }
      }).catch(function () {
        inCorso = false;
        B.disabilita(si, false);
        B.disabilita(no, false);
        B.avviso('err', 'Il server non risponde. Riprova tra poco.');
      });
    });
  }

  function aggiornaElenco() {
    if (ultimaRicerca) {
      cerca(false).then(function () { /* il fuoco resta sulla scheda */ });
    }
  }

  function apriScheda(id) {
    return B.chiama('GET', '/api/v1/utenti/' + id).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var u = r.dati;
      aperto = u;
      oggi = r.dataServer || oggi;
      $('s-nome').textContent = u.nome + ' ' + u.cognome;
      $('s-nascita').textContent = B.data(u.dataNascita);
      $('s-cf').textContent = u.codiceFiscale;
      $('s-email').textContent = u.email;
      $('s-prestiti').textContent = u.prestitiAperti + ' su 5' + (u.bloccatoPerRitardo ? ' · bloccato per ritardo' : '');
      $('correggi').setAttribute('href', '/utenti/nuovo?id=' + u.id);
      mostraTessera(u.tessera);
      $('scheda').classList.remove('d-none');
      $('scheda').focus();
      B.annuncia('Scheda di ' + u.nome + ' ' + u.cognome + ' aperta.');
    });
  }

  $('form-ricerca').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    ultimaRicerca = $('q').value.trim();
    cerca(false).catch(function () { B.avviso('err', 'Il server non risponde. Riprova tra poco.'); });
  });
  $('altri').addEventListener('click', function () { pagina++; cerca(true); });

  // l'identificativo (non e' un dato personale) puo' stare nell'indirizzo: si arriva dalla registrazione o da un collegamento
  var id = new URLSearchParams(window.location.search).get('id');
  B.chiama('GET', '/api/v1/autenticazione/sessione').then(function (r) {
    oggi = r.dataServer;
    if (!r.ok) {
      B.gestisciComune(r);
    } else if (id && /^[0-9]+$/.test(id)) {
      apriScheda(id);
    }
  });
})();
