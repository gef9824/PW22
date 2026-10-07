/*
 * S-16 Personale e ruoli (UC-19; EP-14, EP-15, EP-16, EP-17, EP-18, EP-19). Solo per l'amministratore. Valgono per la password
 * provvisoria le stesse regole di S-13: si mostra una sola volta in questa pagina, mai nell'indirizzo, nello storage, nei cookie
 * o nella console, e si svuota dal DOM alla nuova creazione, con «nascondila» e lasciando la pagina. Gli errori di 2.4 (ultimo
 * amministratore, ruoli) sono spiegati in parole; la disattivazione del proprio account chiede una conferma con un avviso in piu'.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 20;
  var RUOLI = [['OPERATORE', 'Operatore'], ['BIBLIOTECARIO', 'Bibliotecario'], ['AMMINISTRATORE', 'Amministratore'], ['UTENTE', 'Utente']];
  var ETICHETTA = { OPERATORE: 'Operatore', BIBLIOTECARIO: 'Bibliotecario', AMMINISTRATORE: 'Amministratore', UTENTE: 'Utente' };
  var pagina = 0;
  var ultimaRicerca = '';
  var mioId = null;
  var inCorso = false;

  function $(id) {
    return document.getElementById(id);
  }

  function esegui(pulsanti, richiesta, alRitorno) {
    if (inCorso) {
      return;
    }
    inCorso = true;
    pulsanti.forEach(function (b) { B.disabilita(b, true); });
    richiesta().then(function (r) {
      inCorso = false;
      pulsanti.forEach(function (b) { B.disabilita(b, false); });
      if (!r.ok && B.gestisciComune(r)) {
        return;
      }
      alRitorno(r);
    }).catch(function () {
      inCorso = false;
      pulsanti.forEach(function (b) { B.disabilita(b, false); });
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  function spiega(r) {
    switch (r.dati && r.dati.codice) {
      case 'ULTIMO_AMMINISTRATORE':
        return 'Questo è l’ultimo amministratore attivo: deve restarne almeno uno. Prima nomina (o riattiva) un altro amministratore, poi riprova.';
      case 'UTENTE_NON_TROVATO': return 'Questo account non esiste più o non è del personale: l’elenco è stato aggiornato.';
      case 'CODICE_FISCALE_GIA_REGISTRATO': return 'Esiste già una persona con questo codice fiscale: cerca l’account e cambia i suoi ruoli, invece di crearne un altro.';
      case 'EMAIL_GIA_REGISTRATA': return 'Questa email è già usata da un altro account.';
      default: return B.messaggioErrore(r);
    }
  }

  function svuotaPassword() {
    $('password-provvisoria').textContent = '';
    $('blocco-password').classList.add('d-none');
  }

  // ------------------------------------------------------------ elenco
  function ruoliTesto(a) {
    return a.ruoli.map(function (r) { return ETICHETTA[r] || r; }).join(', ');
  }

  function riga(a) {
    var tu = a.id === mioId;
    var stato = [a.attivo ? B.el('span', { classe: 'stato stato-ok', testo: 'Attivo' }) : B.el('span', { classe: 'stato stato-neutro', testo: 'Disattivato' })];
    if (a.cambioPasswordRichiesto) {
      stato.push(B.el('span', { classe: 'stato stato-warn ms-1', testo: 'Deve cambiare la password' }));
    }
    var azioni = B.el('td', { classe: 'azioni', attr: { 'data-label': 'Azioni' } });
    mostraAzioni(azioni, a, tu);
    return B.el('tr', {}, [
      B.el('td', { testo: a.nome + ' ' + a.cognome + (tu ? ' (tu)' : ''), attr: { 'data-label': 'Nome' } }),
      B.el('td', { testo: ruoliTesto(a), attr: { 'data-label': 'Ruoli' } }),
      B.el('td', { attr: { 'data-label': 'Stato' } }, stato),
      azioni]);
  }

  function mostraAzioni(azioni, a, tu) {
    B.vuota(azioni);
    var ruoli = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm', testo: 'Cambia i ruoli',
      attr: { 'aria-label': 'Cambia i ruoli di ' + a.nome + ' ' + a.cognome } });
    ruoli.addEventListener('click', function () { modificaRuoli(azioni, a, tu); });
    azioni.appendChild(ruoli);
    if (a.attivo) {
      var dis = B.el('button', { type: 'button', classe: 'btn btn-outline-danger btn-sm ms-1', testo: 'Disattiva',
        attr: { 'aria-label': 'Disattiva ' + a.nome + ' ' + a.cognome } });
      dis.addEventListener('click', function () { chiediDisattivazione(azioni, a, tu); });
      azioni.appendChild(dis);
    } else {
      var ria = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'Riattiva',
        attr: { 'aria-label': 'Riattiva ' + a.nome + ' ' + a.cognome } });
      ria.addEventListener('click', function () {
        B.nascondiAvviso();
        esegui([ria], function () { return B.chiama('POST', '/api/v1/personale/' + a.id + '/riattivazione'); }, function (r) {
          if (r.ok) {
            B.avviso('ok', 'Account riattivato: ' + a.nome + ' ' + a.cognome + ' può di nuovo accedere.');
            B.annuncia('Account riattivato.');
          } else {
            B.avviso('err', spiega(r));
          }
          carica(false);
        });
      });
      azioni.appendChild(ria);
    }
  }

  function chiediDisattivazione(azioni, a, tu) {
    B.vuota(azioni);
    var testo = tu
      ? 'Stai disattivando il TUO account: non potrai più accedere appena scade il tuo accesso attuale (fino a 8 ore). Continuare?'
      : 'Disattivare ' + a.nome + ' ' + a.cognome + '? Non potrà più accedere (un accesso già aperto resta valido fino alla scadenza, fino a 8 ore).';
    azioni.appendChild(B.el('p', { classe: 'mb-2 fw-semibold', testo: testo, attr: { id: 'conferma-' + a.id } }));
    var si = B.el('button', { type: 'button', classe: 'btn btn-danger btn-sm', testo: 'Sì, disattiva', attr: { 'aria-describedby': 'conferma-' + a.id } });
    var no = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'No' });
    azioni.appendChild(si);
    azioni.appendChild(no);
    si.focus();
    no.addEventListener('click', function () { mostraAzioni(azioni, a, tu); });
    si.addEventListener('click', function () {
      B.nascondiAvviso();
      esegui([si, no], function () { return B.chiama('POST', '/api/v1/personale/' + a.id + '/disattivazione'); }, function (r) {
        if (r.ok) {
          B.avviso('ok', 'Account disattivato: ' + a.nome + ' ' + a.cognome + '.');
          B.annuncia('Account disattivato.');
        } else {
          B.avviso('err', spiega(r));
          B.annuncia(spiega(r));
        }
        carica(false);
      });
    });
  }

  function modificaRuoli(azioni, a, tu) {
    B.vuota(azioni);
    var form = B.el('form', { classe: 'text-start', attr: { novalidate: '' } });
    var insieme = B.el('fieldset', { id: 'ruoli-modifica-' + a.id });
    insieme.appendChild(B.el('legend', { classe: 'fs-6', testo: 'Ruoli di ' + a.nome + ' ' + a.cognome }));
    RUOLI.forEach(function (r) {
      var id = 'm-' + a.id + '-' + r[0];
      insieme.appendChild(B.el('div', { classe: 'form-check' }, [
        B.el('input', { classe: 'form-check-input', type: 'checkbox', id: id, value: r[0], checked: a.ruoli.indexOf(r[0]) >= 0 }),
        B.el('label', { classe: 'form-check-label', htmlFor: id, testo: r[1] })]));
    });
    form.appendChild(insieme);
    if (tu) {
      form.appendChild(B.el('p', { classe: 'form-text', testo: 'Stai cambiando i tuoi ruoli: valgono dal tuo prossimo accesso.' }));
    }
    var salva = B.el('button', { type: 'submit', classe: 'btn btn-primary btn-sm', testo: 'Salva i ruoli' });
    var annulla = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'Annulla' });
    form.appendChild(B.el('div', { classe: 'mt-2' }, [salva, annulla]));
    azioni.appendChild(form);
    $('m-' + a.id + '-OPERATORE').focus();
    annulla.addEventListener('click', function () { mostraAzioni(azioni, a, tu); });
    form.addEventListener('submit', function (e) {
      e.preventDefault();
      B.pulisciErrori(form);
      B.nascondiAvviso();
      var scelti = RUOLI.map(function (r) { return r[0]; }).filter(function (r) { return $('m-' + a.id + '-' + r).checked; });
      esegui([salva, annulla], function () { return B.chiama('PUT', '/api/v1/personale/' + a.id + '/ruoli', { ruoli: scelti }); }, function (r) {
        if (r.ok) {
          B.avviso('ok', 'Ruoli salvati: ' + ruoliTesto(r.dati) + '. Valgono dal prossimo accesso di ' + a.nome + ' ' + a.cognome + '.');
          B.annuncia('Ruoli salvati.');
          carica(false);
          return;
        }
        if (r.stato === 400) {
          B.erroreSulCampo(form, 'ruoli-modifica-' + a.id, 'Deve restare almeno un ruolo di servizio (operatore, bibliotecario o amministratore).');
          B.avviso('err', 'Deve restare almeno un ruolo di servizio (operatore, bibliotecario o amministratore).');
          return;
        }
        B.avviso('err', spiega(r));
        B.annuncia(spiega(r));
        if (r.dati && r.dati.codice === 'UTENTE_NON_TROVATO') {
          carica(false);
        }
      });
    });
  }

  function carica(aggiungi) {
    if (!aggiungi) {
      pagina = 0;
    }
    var q = ultimaRicerca ? '&q=' + encodeURIComponent(ultimaRicerca) : '';
    return B.chiama('GET', '/api/v1/personale?pagina=' + pagina + '&dimensione=' + DIMENSIONE + q).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          if (r.stato === 400) {
            B.erroreSulCampo($('form-ricerca'), 'q', 'Scrivi almeno 2 caratteri: il codice fiscale, l’email o l’inizio del cognome.');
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
      r.dati.contenuto.forEach(function (a) { corpo.appendChild(riga(a)); });
      var n = r.dati.totaleElementi;
      $('conteggio').textContent = n + (n === 1 ? ' account' : ' account');
      $('vuoto').classList.toggle('d-none', n > 0);
      $('altri').classList.toggle('d-none', pagina + 1 >= r.dati.totalePagine);
    }).catch(function () {
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  $('form-ricerca').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    ultimaRicerca = $('q').value.trim();
    carica(false);
  });
  $('altri').addEventListener('click', function () { pagina++; carica(true); });

  // ------------------------------------------------------------ nuovo account
  RUOLI.forEach(function (r) {
    $('scelta-ruoli').appendChild(B.el('div', { classe: 'form-check form-check-inline' }, [
      B.el('input', { classe: 'form-check-input', type: 'checkbox', id: 'nuovo-' + r[0], value: r[0] }),
      B.el('label', { classe: 'form-check-label', htmlFor: 'nuovo-' + r[0], testo: r[1] })]));
  });

  $('form-account').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso) {
      return;
    }
    B.pulisciErrori(this);
    B.nascondiAvviso();
    svuotaPassword();
    $('esito').classList.add('d-none');
    var ruoli = RUOLI.map(function (r) { return r[0]; }).filter(function (r) { return $('nuovo-' + r).checked; });
    var corpo = { nome: $('nome').value, cognome: $('cognome').value, dataNascita: $('dataNascita').value,
      codiceFiscale: $('codiceFiscale').value, email: $('email').value, ruoli: ruoli };
    esegui([$('crea')], function () { return B.chiama('POST', '/api/v1/personale', corpo); }, function (r) {
      if (!r.ok) {
        var codice = r.dati && r.dati.codice;
        if (codice === 'CODICE_FISCALE_GIA_REGISTRATO') {
          B.erroreSulCampo($('form-account'), 'codiceFiscale', spiega(r));
          B.avviso('err', spiega(r));
        } else if (codice === 'EMAIL_GIA_REGISTRATA') {
          B.erroreSulCampo($('form-account'), 'email', spiega(r));
          B.avviso('err', spiega(r));
        } else {
          B.mostraErrore($('form-account'), r);
        }
        B.annuncia(r.stato === 400 ? 'Controlla i campi evidenziati.' : spiega(r));
        return;
      }
      var a = r.dati.account;
      $('esito-nome').textContent = a.nome + ' ' + a.cognome + ' · ' + ruoliTesto(a);
      $('password-provvisoria').textContent = r.dati.passwordProvvisoria;
      $('blocco-password').classList.remove('d-none');
      $('form-account').reset();
      $('esito').classList.remove('d-none');
      B.annuncia('Account creato. La password provvisoria è nel riquadro: annotala, non verrà più mostrata.');
      $('password-provvisoria').focus();
      carica(false);
    });
  });

  $('nascondi-password').addEventListener('click', function () {
    svuotaPassword();
    B.annuncia('Password nascosta.');
    $('esito').focus();
  });
  window.addEventListener('pagehide', svuotaPassword);
  window.addEventListener('beforeunload', svuotaPassword);

  B.chiama('GET', '/api/v1/autenticazione/sessione').then(function (r) {
    if (r.ok) {
      mioId = r.dati.id;
    } else {
      B.gestisciComune(r);
    }
    return carica(false);
  });
})();
