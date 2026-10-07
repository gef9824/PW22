/*
 * S-15 Gestione degli spazi (UC-12; EP-37, EP-45, EP-46, EP-47, EP-48, EP-49, EP-50). Solo per l'amministratore. Crea e rinomina
 * gli spazi, aggiunge e modifica i posti, chiude e riapre. La chiusura chiede conferma e dice in parole che le prenotazioni gia'
 * confermate restano valide (G-11, API-15) e quante sono. Le regole (capienza di un posto o di una sala, codici unici) sono del
 * server: la pagina riporta i suoi messaggi. Una richiesta alla volta (doppio invio ignorato).
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var TIPI = { SALA_LETTURA: 'Sala lettura', SALA_STUDIO: 'Sala studio', SALA_GRUPPI: 'Sala per gruppi' };
  var inCorso = false;
  var apertiPrima = {}; // quali spazi erano aperti, per non richiuderli a ogni ricarico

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

  /** Il messaggio in parole per gli errori di spazi e risorse; il dettaglio e' quello del server. */
  function spiega(r) {
    var codice = r.dati && r.dati.codice;
    switch (codice) {
      case 'CAPIENZA_NON_COERENTE':
        // il messaggio del server dice gia' quale regola vale (posto singolo con capienza 1; sala per gruppi unica e da almeno 2 persone)
        return r.dati.messaggio || 'La capienza non è coerente con il tipo di spazio.';
      case 'RISORSA_GIA_PRESENTE': return 'In questo spazio c’è già un posto con questo codice: scegline un altro.';
      case 'SPAZIO_GIA_PRESENTE': return 'Esiste già uno spazio con questo nome (maiuscole e accenti non contano): scegline un altro.';
      case 'SPAZIO_NON_TROVATO':
      case 'RISORSA_NON_TROVATA': return 'Questo elemento non esiste più (forse lo ha tolto un altro amministratore): l’elenco è stato aggiornato.';
      default: return B.messaggioErrore(r);
    }
  }

  function errore(modulo, r, mappa) {
    var codice = r.dati && r.dati.codice;
    if (r.stato === 400 && r.dati && r.dati.campi) {
      B.mostraErrore(modulo, { stato: 400, dati: { campi: r.dati.campi.map(function (c) {
        return { campo: mappa && mappa[c.campo] ? mappa[c.campo] : c.campo, messaggio: c.messaggio };
      }) } });
      return;
    }
    var testo = spiega(r);
    if (codice === 'SPAZIO_GIA_PRESENTE' && mappa && mappa.nome) {
      B.erroreSulCampo(modulo, mappa.nome, testo);
    } else if (codice === 'RISORSA_GIA_PRESENTE' && mappa && mappa.codice) {
      B.erroreSulCampo(modulo, mappa.codice, testo);
    } else if (codice === 'CAPIENZA_NON_COERENTE' && mappa && mappa.capienza) {
      B.erroreSulCampo(modulo, mappa.capienza, testo);
    }
    B.avviso('err', testo);
    B.annuncia(testo);
    if (codice === 'SPAZIO_NON_TROVATO' || codice === 'RISORSA_NON_TROVATA') {
      carica();
    }
  }

  // ------------------------------------------------------------ nuovo spazio
  $('form-spazio').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    esegui([$('crea-spazio')], function () {
      return B.chiama('POST', '/api/v1/spazi', { nome: $('spazio-nome').value, tipo: $('spazio-tipo').value });
    }, function (r) {
      if (r.ok) {
        $('form-spazio').reset();
        apertiPrima['s' + r.dati.id] = true;
        B.avviso('ok', 'Spazio creato: ' + r.dati.nome + '. Ora aggiungi i posti.');
        carica();
        return;
      }
      errore($('form-spazio'), r, { nome: 'spazio-nome' });
    });
  });

  // ------------------------------------------------------------ un spazio
  function schedaSpazio(s) {
    var attive = s.risorse.filter(function (r) { return r.attiva; }).length;
    var gruppi = s.tipo === 'SALA_GRUPPI';
    var dettagli = B.el('details', { attr: { 'data-spazio': String(s.id) } });
    if (apertiPrima['s' + s.id]) {
      dettagli.open = true;
    }
    dettagli.addEventListener('toggle', function () { apertiPrima['s' + s.id] = dettagli.open; });
    dettagli.appendChild(B.el('summary', { classe: 'fw-semibold', testo: s.nome + ' · ' + (TIPI[s.tipo] || s.tipo) + ' · '
      + attive + ' su ' + s.risorse.length + (gruppi ? ' sale aperte' : ' posti aperti') }));

    // rinomina
    var formNome = B.el('form', { classe: 'row g-2 align-items-end mt-2', attr: { novalidate: '' } });
    var idNome = 'rinomina-' + s.id;
    formNome.appendChild(B.el('div', { classe: 'col-12 col-md-6' }, [
      B.el('label', { classe: 'form-label', htmlFor: idNome, testo: 'Nome dello spazio' }),
      B.el('input', { classe: 'form-control', id: idNome, name: 'nome', type: 'text', value: s.nome, maxLength: 60 })]));
    var salvaNome = B.el('button', { type: 'submit', classe: 'btn btn-outline-primary', testo: 'Rinomina' });
    formNome.appendChild(B.el('div', { classe: 'col-12 col-md-3 d-grid' }, [salvaNome]));
    formNome.addEventListener('submit', function (e) {
      e.preventDefault();
      B.pulisciErrori(formNome);
      B.nascondiAvviso();
      esegui([salvaNome], function () { return B.chiama('PUT', '/api/v1/spazi/' + s.id, { nome: $(idNome).value }); }, function (r) {
        if (r.ok) {
          B.avviso('ok', 'Spazio rinominato: ' + r.dati.nome + '.');
          carica();
        } else {
          errore(formNome, r, { nome: idNome });
        }
      });
    });
    dettagli.appendChild(formNome);

    // posti
    var tabella = B.el('table', { classe: 'table table-cards align-middle mt-3' });
    tabella.appendChild(B.el('caption', { classe: 'visually-hidden', testo: gruppi ? 'Sale di ' + s.nome : 'Posti di ' + s.nome }));
    tabella.appendChild(B.el('thead', {}, [B.el('tr', {}, [
      B.el('th', { scope: 'col', testo: 'Codice' }), B.el('th', { scope: 'col', testo: 'Capienza' }),
      B.el('th', { scope: 'col', testo: 'Stato' }), B.el('th', { scope: 'col', testo: 'Azioni' })])]));
    var corpo = B.el('tbody');
    s.risorse.forEach(function (r) { corpo.appendChild(rigaRisorsa(s, r)); });
    tabella.appendChild(corpo);
    dettagli.appendChild(tabella);
    if (s.risorse.length === 0) {
      dettagli.appendChild(B.el('p', { testo: gruppi ? 'Nessuna sala: aggiungila qui sotto.' : 'Nessun posto: aggiungilo qui sotto.' }));
    }

    // aggiunta
    var formNuova = B.el('form', { classe: 'row g-2 align-items-end mt-2', attr: { novalidate: '' } });
    var idCodice = 'nuovo-codice-' + s.id;
    var idCapienza = 'nuova-capienza-' + s.id;
    formNuova.appendChild(B.el('div', { classe: 'col-12 col-md-4' }, [
      B.el('label', { classe: 'form-label', htmlFor: idCodice, testo: gruppi ? 'Codice della sala' : 'Codice del posto' }),
      B.el('input', { classe: 'form-control', id: idCodice, name: 'codice', type: 'text', maxLength: 20 })]));
    formNuova.appendChild(B.el('div', { classe: 'col-6 col-md-3' }, [
      B.el('label', { classe: 'form-label', htmlFor: idCapienza, testo: 'Capienza' }),
      B.el('input', { classe: 'form-control', id: idCapienza, name: 'capienza', type: 'number', min: '1', value: gruppi ? '12' : '1' })]));
    var aggiungi = B.el('button', { type: 'submit', classe: 'btn btn-outline-primary', testo: gruppi ? 'Aggiungi la sala' : 'Aggiungi il posto' });
    formNuova.appendChild(B.el('div', { classe: 'col-6 col-md-3 d-grid' }, [aggiungi]));
    formNuova.addEventListener('submit', function (e) {
      e.preventDefault();
      B.pulisciErrori(formNuova);
      B.nascondiAvviso();
      esegui([aggiungi], function () {
        return B.chiama('POST', '/api/v1/spazi/' + s.id + '/risorse', { codice: $(idCodice).value, capienza: Number($(idCapienza).value) });
      }, function (r) {
        if (r.ok) {
          apertiPrima['s' + s.id] = true;
          B.avviso('ok', 'Aggiunto: ' + r.dati.codice + '.');
          B.annuncia('Aggiunto ' + r.dati.codice);
          carica();
        } else {
          errore(formNuova, r, { codice: idCodice, capienza: idCapienza });
        }
      });
    });
    dettagli.appendChild(formNuova);
    return dettagli;
  }

  function rigaRisorsa(s, r) {
    var azioni = B.el('td', { classe: 'azioni', attr: { 'data-label': 'Azioni' } });
    var stato = r.attiva ? B.el('span', { classe: 'stato stato-ok', testo: 'Aperto' }) : B.el('span', { classe: 'stato stato-neutro', testo: 'Chiuso' });
    var riga = B.el('tr', {}, [
      B.el('td', { testo: r.codice, attr: { 'data-label': 'Codice' } }),
      B.el('td', { testo: String(r.capienza), attr: { 'data-label': 'Capienza' } }),
      B.el('td', { attr: { 'data-label': 'Stato' } }, [stato]),
      azioni]);
    mostraAzioni(azioni, s, r);
    return riga;
  }

  function mostraAzioni(azioni, s, r) {
    B.vuota(azioni);
    var modifica = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm', testo: 'Modifica',
      attr: { 'aria-label': 'Modifica ' + r.codice } });
    modifica.addEventListener('click', function () { modificaRisorsa(azioni, s, r); });
    azioni.appendChild(modifica);
    if (r.attiva) {
      var chiudi = B.el('button', { type: 'button', classe: 'btn btn-outline-danger btn-sm ms-1', testo: 'Chiudi', attr: { 'aria-label': 'Chiudi ' + r.codice } });
      chiudi.addEventListener('click', function () { chiediChiusura(azioni, s, r); });
      azioni.appendChild(chiudi);
    } else {
      var riapri = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'Riapri', attr: { 'aria-label': 'Riapri ' + r.codice } });
      riapri.addEventListener('click', function () {
        B.nascondiAvviso();
        esegui([riapri], function () { return B.chiama('POST', '/api/v1/risorse/' + r.id + '/attivazione'); }, function (x) {
          if (x.ok) {
            B.avviso('ok', r.codice + ' riaperto: torna prenotabile.');
            B.annuncia(r.codice + ' riaperto');
            apertiPrima['s' + s.id] = true;
            carica();
          } else {
            errore($('spazi'), x, null);
          }
        });
      });
      azioni.appendChild(riapri);
    }
  }

  function modificaRisorsa(azioni, s, r) {
    B.vuota(azioni);
    var idC = 'mod-codice-' + r.id;
    var idK = 'mod-capienza-' + r.id;
    var form = B.el('form', { classe: 'row g-2 align-items-end', attr: { novalidate: '' } });
    form.appendChild(B.el('div', { classe: 'col-6' }, [B.el('label', { classe: 'form-label', htmlFor: idC, testo: 'Codice' }),
      B.el('input', { classe: 'form-control', id: idC, type: 'text', value: r.codice, maxLength: 20 })]));
    form.appendChild(B.el('div', { classe: 'col-6' }, [B.el('label', { classe: 'form-label', htmlFor: idK, testo: 'Capienza' }),
      B.el('input', { classe: 'form-control', id: idK, type: 'number', min: '1', value: String(r.capienza) })]));
    var salva = B.el('button', { type: 'submit', classe: 'btn btn-primary btn-sm', testo: 'Salva' });
    var annulla = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'Annulla' });
    form.appendChild(B.el('div', { classe: 'col-12' }, [salva, annulla]));
    azioni.appendChild(form);
    $(idC).focus();
    annulla.addEventListener('click', function () { mostraAzioni(azioni, s, r); });
    form.addEventListener('submit', function (e) {
      e.preventDefault();
      B.pulisciErrori(form);
      B.nascondiAvviso();
      esegui([salva, annulla], function () {
        return B.chiama('PUT', '/api/v1/risorse/' + r.id, { codice: $(idC).value, capienza: Number($(idK).value) });
      }, function (x) {
        if (x.ok) {
          B.avviso('ok', 'Modifiche salvate: ' + x.dati.codice + '.');
          apertiPrima['s' + s.id] = true;
          carica();
        } else {
          errore(form, x, { codice: idC, capienza: idK });
        }
      });
    });
  }

  /** Conferma nella pagina prima di chiudere: dice cosa succede alle prenotazioni gia' fatte. */
  function chiediChiusura(azioni, s, r) {
    B.vuota(azioni);
    azioni.appendChild(B.el('p', { classe: 'mb-2 fw-semibold', attr: { id: 'conferma-' + r.id },
      testo: 'Chiudere ' + r.codice + '? Non si potrà più prenotare. Le prenotazioni già confermate NON vengono annullate: resteranno valide e dovrai avvisare tu gli utenti (la pagina ti dice quante sono).' }));
    var si = B.el('button', { type: 'button', classe: 'btn btn-danger btn-sm', testo: 'Sì, chiudi ' + r.codice, attr: { 'aria-describedby': 'conferma-' + r.id } });
    var no = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'No, lascia aperto' });
    azioni.appendChild(si);
    azioni.appendChild(no);
    si.focus();
    no.addEventListener('click', function () { mostraAzioni(azioni, s, r); });
    si.addEventListener('click', function () {
      B.nascondiAvviso();
      esegui([si, no], function () { return B.chiama('POST', '/api/v1/risorse/' + r.id + '/disattivazione'); }, function (x) {
        if (!x.ok) {
          errore($('spazi'), x, null);
          return;
        }
        var n = x.dati.prenotazioniFutureConfermate;
        var testo = n === 0
          ? r.codice + ' chiuso. Non ci sono prenotazioni future da gestire.'
          : r.codice + ' chiuso. Ci ' + (n === 1 ? 'è 1 prenotazione confermata futura che resta valida' : 'sono ' + n + ' prenotazioni confermate future che restano valide')
            + ': non vengono annullate, vanno gestite a mano avvisando gli utenti.';
        B.avviso(n === 0 ? 'ok' : 'warn', testo);
        B.annuncia(testo);
        apertiPrima['s' + s.id] = true;
        carica();
      });
    });
  }

  function carica() {
    return B.chiama('GET', '/api/v1/spazi').then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var zona = $('spazi');
      B.vuota(zona);
      r.dati.forEach(function (s) { zona.appendChild(B.el('div', { classe: 'card card-body mb-3' }, [schedaSpazio(s)])); });
    }).catch(function () {
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  carica();
})();
