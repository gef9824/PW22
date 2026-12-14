/*
 * Disponibilità e prenotazione degli spazi. Cinque passi:
 * spazio, giorno, fascia, posto, conferma. Il browser non decide nulla: mostra ciò che dicono le API (prenotabile,
 * risorseLibere, aperto) e il server rifà ogni controllo alla conferma. Nessun dato entra come HTML.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var TIPI = { SALA_LETTURA: 'Sala lettura', SALA_STUDIO: 'Sala studio', SALA_GRUPPI: 'Sala per gruppi' };
  var GIORNI_OFFERTI = 8; // oggi e i 7 successivi

  var scelta = { spazio: null, giorno: null, fascia: null, risorsa: null };
  var oggi = null;
  var ruoli = null; // null = visitatore
  var scarto = 0;   // differenza fra l'orologio del server e quello del browser, solo per l'avviso del passo 5
  var MINUTI_ANNULLAMENTO = 119; // come Fascia.MINUTI_ANNULLAMENTO: si annulla finché ora < inizio - 119 minuti

  function annuncia(testo) {
    document.getElementById('stato-scelta').textContent = testo;
  }

  function mostraPasso(id, visibile) {
    document.getElementById(id).classList.toggle('d-none', !visibile);
  }

  function segnaScelto(contenitore, bottone, classe) {
    Array.prototype.forEach.call(contenitore.querySelectorAll('button'), function (b) {
      b.classList.remove(classe);
      b.setAttribute('aria-pressed', 'false');
    });
    bottone.classList.add(classe);
    bottone.setAttribute('aria-pressed', 'true');
  }

  /** Millisecondi di un istante AAAA-MM-GGThh:mm(:ss) letto senza fuso: serve solo a confrontare due istanti di Roma. */
  function msLocali(iso) {
    var p = iso.split(/[-T:.]/).map(Number);
    return Date.UTC(p[0], p[1] - 1, p[2], p[3], p[4], p[5] || 0);
  }

  /** Vero se, con l'ora del server, la fascia è già oltre il limite di annullamento (per le 10:00 dalle 08:01:00). */
  function oltreLimiteAnnullamento(inizioFascia) {
    var adesso = new Date(Date.now() + scarto).toLocaleString('sv-SE', { timeZone: 'Europe/Rome', hour12: false }).replace(' ', 'T');
    return msLocali(adesso) >= msLocali(inizioFascia) - MINUTI_ANNULLAMENTO * 60000;
  }

  function gestisciErrore(r) {
    if (B.gestisciComune(r)) {
      return;
    }
    B.avviso('err', B.messaggioErrore(r));
  }

  // ---------------------------------------------------------------- passo 1: spazi
  function mostraSpazi(spazi) {
    var zona = document.getElementById('spazi');
    B.vuota(zona);
    spazi.forEach(function (s) {
      var attive = s.risorse.filter(function (r) { return r.attiva; }).length;
      var nome = s.nome + ' – ' + (TIPI[s.tipo] || s.tipo);
      var b = B.el('button', { type: 'button', classe: 'btn btn-outline-primary w-100 text-start h-100',
        attr: { 'aria-pressed': 'false', 'data-spazio': String(s.id) } }, [
        B.el('strong', { testo: s.nome }),
        B.el('span', { classe: 'd-block small', testo: (TIPI[s.tipo] || s.tipo) + ' · '
          + attive + (s.tipo === 'SALA_GRUPPI' ? (attive === 1 ? ' sala' : ' sale') : (attive === 1 ? ' posto' : ' posti')) })
      ]);
      b.addEventListener('click', function () {
        segnaScelto(zona, b, 'active');
        scelta = { spazio: s, giorno: null, fascia: null, risorsa: null };
        annuncia('Spazio scelto: ' + nome);
        B.nascondiAvviso();
        mostraPasso('passo-fascia', false);
        mostraPasso('passo-posto', false);
        mostraPasso('passo-conferma', false);
        mostraGiorni();
      });
      zona.appendChild(B.el('div', { classe: 'col-12 col-md-4' }, [b]));
    });
  }

  // ---------------------------------------------------------------- passo 2: giorni
  function mostraGiorni() {
    var zona = document.getElementById('giorni');
    B.vuota(zona);
    for (var i = 0; i < GIORNI_OFFERTI; i++) {
      (function (iso) {
        var testo = B.dataEstesa(iso).split(' ');
        var b = B.el('button', { type: 'button', classe: 'giorno', attr: { 'aria-pressed': 'false',
          'aria-label': B.dataEstesa(iso), 'data-giorno': iso } }, [
          B.el('small', { testo: testo[0].substring(0, 3) }),
          B.el('strong', { testo: testo[1] }),
          B.el('small', { testo: testo[2].substring(0, 3) })
        ]);
        b.addEventListener('click', function () {
          segnaScelto(zona, b, 'scelto');
          scelta.giorno = iso;
          scelta.fascia = null;
          scelta.risorsa = null;
          annuncia('Giorno scelto: ' + B.dataEstesa(iso));
          mostraPasso('passo-posto', false);
          mostraPasso('passo-conferma', false);
          caricaFasce();
        });
        zona.appendChild(b);
      })(B.piuGiorni(oggi, i));
    }
    mostraPasso('passo-giorno', true);
  }

  // ---------------------------------------------------------------- passo 3: fasce
  function caricaFasce() {
    var url = B.URL.disponibilita + '/fasce?spazioId=' + scelta.spazio.id + '&data=' + scelta.giorno;
    return B.chiama('GET', url).then(function (r) {
      if (!r.ok) {
        gestisciErrore(r);
        return;
      }
      var zona = document.getElementById('fasce');
      B.vuota(zona);
      document.getElementById('chiuso').classList.toggle('d-none', r.dati.aperto);
      var gruppi = scelta.spazio.tipo === 'SALA_GRUPPI';
      r.dati.fasce.forEach(function (f) {
        var motivo;
        var libero = f.risorseLibere > 0;
        if (!f.prenotabile) {
          motivo = 'Non prenotabile (già iniziata o oltre i 7 giorni)';
        } else if (!libero) {
          motivo = gruppi ? 'Sala occupata' : 'Nessun posto libero';
        } else {
          motivo = gruppi ? 'Sala libera' : f.risorseLibere + (f.risorseLibere === 1 ? ' posto libero' : ' posti liberi');
        }
        var intervallo = B.ora(f.inizioFascia) + ' – ' + String(Number(B.ora(f.inizioFascia).substring(0, 2)) + 1).padStart(2, '0') + ':00';
        var b = B.el('button', { type: 'button', classe: 'fascia', disabled: !(f.prenotabile && libero),
          attr: { 'aria-pressed': 'false', 'data-inizio': f.inizioFascia } }, [B.el('strong', { testo: intervallo }), B.el('span', { testo: motivo })]);
        b.addEventListener('click', function () {
          segnaScelto(zona, b, 'scelta');
          scelta.fascia = f.inizioFascia;
          scelta.risorsa = null;
          annuncia('Fascia scelta: ' + intervallo);
          mostraPasso('passo-conferma', false);
          caricaPosti();
        });
        zona.appendChild(B.el('div', { classe: 'col-6 col-md-3 col-lg-2' }, [b]));
      });
      mostraPasso('passo-fascia', true);
    });
  }

  // ---------------------------------------------------------------- passo 4: posti
  function caricaPosti() {
    var url = B.URL.disponibilita + '/risorse?spazioId=' + scelta.spazio.id + '&inizioFascia=' + encodeURIComponent(scelta.fascia);
    return B.chiama('GET', url).then(function (r) {
      if (!r.ok) {
        gestisciErrore(r);
        return;
      }
      scarto = r.scartoMs;
      var zona = document.getElementById('posti');
      B.vuota(zona);
      document.getElementById('nessun-posto').classList.toggle('d-none', r.dati.length > 0);
      r.dati.forEach(function (p) {
        var etichetta = scelta.spazio.tipo === 'SALA_GRUPPI' ? p.codice + ' (' + p.capienza + ' persone)' : p.codice;
        var b = B.el('button', { type: 'button', classe: 'posto', testo: etichetta, attr: { 'aria-pressed': 'false', 'data-risorsa': String(p.id) } });
        b.addEventListener('click', function () {
          segnaScelto(zona, b, 'scelto');
          scelta.risorsa = p;
          mostraConferma('Posto scelto: ' + etichetta + '.');
        });
        zona.appendChild(b);
      });
      mostraPasso('passo-posto', true);
    });
  }

  // ---------------------------------------------------------------- passo 5: conferma
  function mostraConferma(annuncio) {
    document.getElementById('riepilogo').textContent = scelta.spazio.nome + ', posto ' + scelta.risorsa.codice + ': '
      + B.dataEstesa(scelta.giorno) + ', dalle ' + B.ora(scelta.fascia) + '.';
    // l'avviso è solo un'anteprima (alla conferma decide il server): si legge nell'annuncio e accanto al pulsante
    var oltre = oltreLimiteAnnullamento(scelta.fascia);
    var avviso = document.getElementById('avviso-annullamento');
    avviso.classList.toggle('d-none', !oltre);
    var pulsante = document.getElementById('conferma');
    if (oltre) {
      pulsante.setAttribute('aria-describedby', 'avviso-annullamento');
    } else {
      pulsante.removeAttribute('aria-describedby');
    }
    annuncia(oltre ? annuncio + ' ' + avviso.textContent : annuncio);
    var utente = ruoli !== null && ruoli.indexOf('UTENTE') >= 0;
    document.getElementById('azione-utente').classList.toggle('d-none', !utente);
    document.getElementById('azione-visitatore').classList.toggle('d-none', ruoli !== null);
    document.getElementById('azione-personale').classList.toggle('d-none', ruoli === null || utente);
    mostraPasso('passo-conferma', true);
  }

  function conferma() {
    var pulsante = document.getElementById('conferma');
    B.nascondiAvviso();
    B.disabilita(pulsante, true);
    B.chiama('POST', B.URL.prenotazioni, { risorsaId: scelta.risorsa.id, inizioFascia: scelta.fascia }).then(function (r) {
      B.disabilita(pulsante, false);
      if (r.ok) {
        window.location.href = '/me/prenotazioni?confermata=' + r.dati.id;
        return;
      }
      if (B.gestisciComune(r)) {
        return;
      }
      B.avviso('err', B.messaggioErrore(r));
      var codice = r.dati && r.dati.codice;
      if (codice === 'RISORSA_GIA_PRENOTATA' || codice === 'CONFLITTO_DI_CONCORRENZA') {
        // un'altra richiesta ha preso il posto: si ricaricano fasce e posti liberi; la scelta del posto si perde
        scelta.risorsa = null;
        mostraPasso('passo-conferma', false);
        caricaFasce().then(caricaPosti);
      } else if (codice === 'FASCIA_GIA_INIZIATA' || codice === 'RISORSA_NON_ATTIVA') {
        scelta.risorsa = null;
        mostraPasso('passo-conferma', false);
        caricaFasce().then(caricaPosti);
      }
    }).catch(function () {
      B.disabilita(pulsante, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  document.getElementById('conferma').addEventListener('click', conferma);

  Promise.all([B.chiama('GET', B.URL.sessione), B.chiama('GET', B.URL.spazi)]).then(function (r) {
    ruoli = r[0].ok && r[0].dati ? r[0].dati.ruoli : null;
    if (r[0].ok && r[0].dati && r[0].dati.cambioPasswordRichiesto) {
      B.gestisciComune({ stato: 403, dati: { codice: 'CAMBIO_PASSWORD_RICHIESTO' } });
      return;
    }
    if (!r[1].ok) {
      gestisciErrore(r[1]);
      return;
    }
    oggi = r[1].dataServer || new Date().toLocaleDateString('sv-SE');
    mostraSpazi(r[1].dati);
  }).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
