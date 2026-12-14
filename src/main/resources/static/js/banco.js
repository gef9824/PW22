/*
 * Banco prestiti. Pensata per il lettore di codici, che
 * scrive come una tastiera e preme Invio: ogni passo si conclude con Invio e il cursore passa da solo al successivo; ogni
 * passo è annunciato a chi usa un lettore di schermo. Mentre una richiesta è in corso i pulsanti sono disabilitati e un
 * secondo Invio non parte (doppio invio). Nessuna regola di business: le regole le applica il server, la pagina mostra
 * il suo messaggio. I dati personali non entrano mai nell'indirizzo della pagina né nei messaggi d'errore.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var GIORNI_DI_PRESTITO = 30; // solo per l'anteprima: la scadenza vera è dataScadenza della risposta

  var oggi = null;
  var utente = null;   // { id, nome, cognome } scelto per il prestito
  var copia = null;    // codice inventario della copia trovata per il prestito
  var prestito = null; // codice inventario della copia con il prestito da chiudere
  var inCorso = false; // una richiesta è in volo: ogni altro invio è ignorato

  var $ = B.$;

  function nomeCompleto(u) {
    return u.nome + ' ' + u.cognome;
  }

  function situazione(t) {
    switch (t.situazione) {
      case 'VALIDA': return ['Tessera valida fino al ' + B.data(t.dataScadenza), 'stato-ok'];
      case 'SCADUTA': return ['Tessera scaduta il ' + B.data(t.dataScadenza), 'stato-err'];
      case 'IN_ATTESA': return ['Tessera in attesa di attivazione', 'stato-warn'];
      default: return ['Nessuna tessera', 'stato-neutro'];
    }
  }

  function occupato(si) {
    inCorso = si;
    ['cerca-utente', 'cerca-copia', 'cerca-prestito', 'registra-prestito', 'registra-restituzione'].forEach(function (id) {
      if (si) {
        $(id).setAttribute('data-prima', $(id).disabled ? 'si' : 'no');
        $(id).disabled = true;
      } else {
        $(id).disabled = $(id).getAttribute('data-prima') === 'si';
        $(id).removeAttribute('data-prima');
      }
    });
    if (!si) {
      aggiornaPulsanti();
    }
  }

  function aggiornaPulsanti() {
    var pronto = utente !== null && copia !== null;
    $('registra-prestito').disabled = !pronto;
    $('registra-prestito-motivo').textContent = pronto ? 'Pronto: premi Invio per registrare.'
      : (utente === null ? 'Prima cerca e scegli l\'utente.' : 'Ora cerca la copia.');
    var pronta = prestito !== null;
    $('registra-restituzione').disabled = !pronta;
    $('ritira').disabled = !pronta;
    $('registra-restituzione-motivo').textContent = pronta ? 'Pronto: premi Invio per registrare.' : 'Prima cerca il prestito.';
  }

  function pulisciCampo(id) {
    B.pulisciErrori($(id).form);
  }

  /**
   * Dopo una registrazione: rimette il cursore dove serve e porta in vista l'avviso con l'esito. Sul telefono l'avviso in
   * cima resta fuori schermo; il focus senza scorrimento evita che la pagina torni giù al campo. Se l'avviso è già
   * visibile (di solito su desktop) la pagina non si muove.
   */
  function mostraEsito(idFocus) {
    if (idFocus) {
      $(idFocus).focus({ preventScroll: true });
    }
    var banner = $('banner');
    var r = banner.getBoundingClientRect();
    if (r.top < 0 || r.bottom > window.innerHeight) {
      banner.scrollIntoView({ block: 'start' });
    }
  }

  /** Esegue una richiesta una alla volta; gli errori comuni (401, 403 con cambio password) li gestisce la pagina. */
  function esegui(richiesta, alRitorno) {
    if (inCorso) {
      return;
    }
    occupato(true);
    richiesta().then(function (r) {
      occupato(false);
      if (!r.ok && B.gestisciComune(r)) {
        return;
      }
      alRitorno(r);
    }).catch(function () {
      occupato(false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
      mostraEsito(null);
    });
  }

  // ------------------------------------------------------------ 1. utente
  function mostraUtente(u, tessera, prestitiAperti, bloccato) {
    var s = situazione(tessera);
    var blocco = $('scheda-utente');
    B.vuota(blocco);
    blocco.classList.remove('d-none');
    blocco.appendChild(B.el('strong', { testo: nomeCompleto(u) }));
    blocco.appendChild(B.el('div', {}, [
      B.el('span', { classe: 'stato ' + s[1], testo: s[0] }), ' ',
      B.el('span', { classe: 'stato ' + (prestitiAperti >= 5 ? 'stato-warn' : 'stato-neutro'), testo: 'Prestiti aperti: ' + prestitiAperti + ' su 5' }),
      bloccato ? B.el('span', { classe: 'stato stato-err ms-1', testo: 'Bloccato per ritardo' }) : ''
    ]));
    var avvisi = [];
    if (tessera.situazione !== 'VALIDA') { avvisi.push('la tessera non è valida'); }
    if (prestitiAperti >= 5) { avvisi.push('ha già 5 prestiti aperti'); }
    if (bloccato) { avvisi.push('ha un prestito in ritardo da più di 15 giorni'); }
    if (avvisi.length) {
      blocco.appendChild(B.el('div', { classe: 'mt-1', testo: 'Attenzione: ' + avvisi.join('; ') + '. Il prestito sarà rifiutato.' }));
    }
  }

  function scegliUtente(u) {
    esegui(function () { return B.chiama('GET', B.URL.utenti + '/' + u.id); }, function (r) {
      if (!r.ok) {
        B.avviso('err', B.messaggioErrore(r));
        return;
      }
      utente = { id: r.dati.id, nome: r.dati.nome, cognome: r.dati.cognome };
      B.vuota($('risultati-utente'));
      mostraUtente(utente, r.dati.tessera, r.dati.prestitiAperti, r.dati.bloccatoPerRitardo);
      aggiornaPulsanti();
      B.annuncia('Utente scelto: ' + nomeCompleto(utente) + '. Ora il codice della copia.');
      $('codice-prestito').focus();
    });
  }

  $('form-utente').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso) {
      return;
    }
    pulisciCampo('q-utente');
    B.nascondiAvviso();
    var q = $('q-utente').value.trim();
    utente = null;
    $('scheda-utente').classList.add('d-none');
    B.vuota($('risultati-utente'));
    aggiornaPulsanti();
    esegui(function () { return B.chiama('GET', B.URL.utenti + '?q=' + encodeURIComponent(q) + '&dimensione=10'); }, function (r) {
      if (!r.ok) {
        if (r.stato === 400) {
          B.erroreSulCampo($('form-utente'), 'q-utente', 'Scrivi almeno 2 caratteri: il codice fiscale, l\x27email o l\x27inizio del cognome.');
        } else {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var trovati = r.dati.contenuto;
      if (trovati.length === 0) {
        B.erroreSulCampo($('form-utente'), 'q-utente', 'Nessun utente trovato.');
        B.annuncia('Nessun utente trovato.');
        $('q-utente').focus();
        return;
      }
      if (trovati.length === 1) {
        scegliUtente(trovati[0]);
        return;
      }
      // più risultati: solo il necessario per riconoscere la persona (nome, ultime 4 del codice fiscale, tessera)
      trovati.forEach(function (u) {
        var s = situazione(u.tessera);
        var b = B.el('button', { type: 'button', classe: 'btn btn-outline-primary w-100 text-start',
          testo: nomeCompleto(u) + ' · CF …' + u.codiceFiscale.slice(-4) + ' · ' + s[0] });
        b.addEventListener('click', function () { scegliUtente(u); });
        $('risultati-utente').appendChild(B.el('li', {}, [b]));
      });
      if (r.dati.totaleElementi > trovati.length) {
        $('risultati-utente').appendChild(B.el('li', { classe: 'form-text', testo: 'Ci sono altri risultati: scrivi più lettere per restringere.' }));
      }
      B.annuncia(r.dati.totaleElementi + ' utenti trovati: scegline uno con Tab e Invio.');
      $('risultati-utente').querySelector('button').focus();
    });
  });

  // ------------------------------------------------------------ 2. copia e prestito
  $('form-copia-prestito').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso) {
      return;
    }
    pulisciCampo('codice-prestito');
    B.nascondiAvviso();
    var codice = $('codice-prestito').value.trim();
    copia = null;
    $('scheda-copia').classList.add('d-none');
    $('anteprima-scadenza').textContent = '';
    aggiornaPulsanti();
    if (!codice) {
      B.erroreSulCampo($('form-copia-prestito'), 'codice-prestito', 'Scrivi o leggi il codice della copia.');
      return;
    }
    esegui(function () { return B.chiama('GET', B.URL.copie + '?codiceInventario=' + encodeURIComponent(codice)); }, function (r) {
      if (!r.ok) {
        if (r.stato === 404) {
          B.erroreSulCampo($('form-copia-prestito'), 'codice-prestito', r.dati && r.dati.messaggio ? r.dati.messaggio : 'Copia non trovata.');
        } else if (r.stato === 400) {
          B.mostraErrore($('form-copia-prestito'), r);
        } else {
          B.avviso('err', B.messaggioErrore(r));
        }
        B.annuncia('Copia non trovata.');
        $('codice-prestito').focus();
        $('codice-prestito').select();
        return;
      }
      var c = r.dati;
      copia = c.codiceInventario;
      var blocco = $('scheda-copia');
      B.vuota(blocco);
      blocco.classList.remove('d-none');
      blocco.appendChild(B.el('strong', { testo: c.titolo.titolo }));
      blocco.appendChild(B.el('div', {}, [
        'Copia ' + c.codiceInventario + ' ',
        c.ritirata ? B.el('span', { classe: 'stato stato-err', testo: 'Ritirata dal servizio' })
          : (c.inPrestito ? B.el('span', { classe: 'stato stato-warn', testo: 'Già in prestito' }) : B.el('span', { classe: 'stato stato-ok', testo: 'Libera' }))
      ]));
      if (c.ritirata || c.inPrestito) {
        blocco.appendChild(B.el('div', { classe: 'mt-1', testo: 'Attenzione: il prestito sarà rifiutato.' }));
      }
      if (oggi) {
        $('anteprima-scadenza').textContent = 'Scadenza prevista: ' + B.dataEstesa(B.piuGiorni(oggi, GIORNI_DI_PRESTITO)) + ' (anteprima: la data definitiva compare dopo la registrazione).';
      }
      aggiornaPulsanti();
      B.annuncia('Copia trovata: ' + c.titolo.titolo + '. Premi Invio per registrare il prestito.');
      $('registra-prestito').focus();
    });
  });

  $('registra-prestito').addEventListener('click', function () {
    if (inCorso || utente === null || copia === null) {
      return;
    }
    B.nascondiAvviso();
    var scelto = utente;
    var codice = copia;
    esegui(function () { return B.chiama('POST', B.URL.prestiti, { utenteId: scelto.id, codiceInventario: codice }); }, function (r) {
      if (!r.ok) {
        // i dati inseriti restano; il messaggio è quello del server (tessera, limite, blocco, copia ritirata o già in prestito)
        B.avviso('err', B.messaggioErrore(r));
        B.annuncia('Prestito non registrato. ' + B.messaggioErrore(r));
        mostraEsito('registra-prestito');
        return;
      }
      var p = r.dati;
      B.avviso('ok', 'Prestito registrato: «' + p.copia.titolo.titolo + '» a ' + nomeCompleto(scelto) + ', da restituire entro il ' + B.data(p.dataScadenza) + '.');
      B.annuncia('Prestito registrato. Scadenza ' + B.data(p.dataScadenza) + '. Puoi cercare il prossimo utente.');
      utente = null;
      copia = null;
      $('form-utente').reset();
      $('form-copia-prestito').reset();
      $('scheda-utente').classList.add('d-none');
      $('scheda-copia').classList.add('d-none');
      $('anteprima-scadenza').textContent = '';
      aggiornaPulsanti();
      mostraEsito('q-utente');
    });
  });

  // ------------------------------------------------------------ restituzione
  $('form-restituzione').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso) {
      return;
    }
    pulisciCampo('codice-restituzione');
    B.nascondiAvviso();
    var codice = $('codice-restituzione').value.trim();
    prestito = null;
    $('scheda-prestito').classList.add('d-none');
    $('ritira').checked = false;
    aggiornaPulsanti();
    if (!codice) {
      B.erroreSulCampo($('form-restituzione'), 'codice-restituzione', 'Scrivi o leggi il codice della copia.');
      return;
    }
    esegui(function () { return B.chiama('GET', B.URL.prestiti + '/aperti?codiceInventario=' + encodeURIComponent(codice)); }, function (r) {
      if (!r.ok) {
        if (r.stato === 404) {
          B.erroreSulCampo($('form-restituzione'), 'codice-restituzione', r.dati && r.dati.messaggio ? r.dati.messaggio : 'Prestito non trovato.');
        } else if (r.stato === 400) {
          B.mostraErrore($('form-restituzione'), r);
        } else {
          B.avviso('err', B.messaggioErrore(r));
        }
        B.annuncia('Nessun prestito aperto per questo codice.');
        $('codice-restituzione').focus();
        $('codice-restituzione').select();
        return;
      }
      var p = r.dati;
      prestito = p.copia.codiceInventario;
      var blocco = $('scheda-prestito');
      B.vuota(blocco);
      blocco.classList.remove('d-none');
      blocco.appendChild(B.el('strong', { testo: p.copia.titolo.titolo }));
      blocco.appendChild(B.el('div', { testo: 'Copia ' + p.copia.codiceInventario + ' · ' + nomeCompleto(p.utente)
        + ' · preso il ' + B.data(p.dataInizio) + ' · scadenza ' + B.data(p.dataScadenza) }));
      blocco.appendChild(p.inRitardo
        ? B.el('span', { classe: 'stato stato-err', testo: 'In ritardo di ' + p.giorniDiRitardo + (p.giorniDiRitardo === 1 ? ' giorno' : ' giorni') })
        : B.el('span', { classe: 'stato stato-ok', testo: 'Nei tempi' }));
      aggiornaPulsanti();
      B.annuncia('Prestito trovato: ' + p.copia.titolo.titolo + '. Premi Invio per registrare la restituzione. Per ritirare la copia spunta prima la casella con Maiuscole e Tab.');
      $('registra-restituzione').focus();
    });
  });

  $('registra-restituzione').addEventListener('click', function () {
    if (inCorso || prestito === null) {
      return;
    }
    B.nascondiAvviso();
    var codice = prestito;
    var ritira = $('ritira').checked;
    esegui(function () { return B.chiama('POST', B.URL.prestiti + '/restituzioni', { codiceInventario: codice, ritiraCopia: ritira }); }, function (r) {
      if (!r.ok) {
        var testo = r.dati && r.dati.codice === 'NESSUN_PRESTITO_APERTO'
          ? 'Questa copia non ha un prestito aperto: la restituzione è già stata registrata. Non serve fare altro.'
          : B.messaggioErrore(r);
        B.avviso(r.dati && r.dati.codice === 'NESSUN_PRESTITO_APERTO' ? 'warn' : 'err', testo);
        B.annuncia(testo);
        if (r.dati && r.dati.codice === 'NESSUN_PRESTITO_APERTO') {
          // il prestito non c'è più: si riparte dal codice
          prestito = null;
          $('scheda-prestito').classList.add('d-none');
          $('ritira').checked = false;
          aggiornaPulsanti();
          $('form-restituzione').reset();
          mostraEsito('codice-restituzione');
        } else {
          mostraEsito('registra-restituzione');
        }
        return;
      }
      var p = r.dati;
      B.avviso('ok', 'Restituzione registrata: «' + p.copia.titolo.titolo + '»' + (ritira ? ' (copia ritirata dal servizio)' : '') + '.');
      B.annuncia('Restituzione registrata' + (ritira ? ', copia ritirata dal servizio' : '') + '. Puoi leggere la copia successiva.');
      prestito = null;
      $('form-restituzione').reset();
      $('scheda-prestito').classList.add('d-none');
      $('ritira').checked = false;
      aggiornaPulsanti();
      mostraEsito('codice-restituzione');
    });
  });

  // la data di oggi viene dal server (intestazione Date) e serve solo all'anteprima della scadenza
  B.chiama('GET', B.URL.sessione).then(function (r) {
    oggi = r.dataServer;
    if (!r.ok) {
      B.gestisciComune(r);
    }
  });
  aggiornaPulsanti();
  $('q-utente').focus();
})();
