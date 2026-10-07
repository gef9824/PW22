/*
 * S-14 Titoli e copie (UC-02; EP-20, EP-21, EP-22, EP-23, EP-24, EP-25, EP-26, EP-27, EP-28, EP-29, EP-30). Ricerca del titolo,
 * scheda modificabile con scelta multipla degli autori, creazione di un autore o di un genere dalla stessa pagina, elenco delle
 * copie con il ritiro. Le regole (ISBN di 13 cifre, codici unici, copia in prestito) le applica il server: la pagina riporta i suoi
 * messaggi in parole. Ogni invio e' protetto dal doppio invio (pulsanti fermi mentre la richiesta e' in corso).
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var titoloAperto = null;   // TitoloDto in modifica, o null per un titolo nuovo
  var autoriScelti = [];     // [{ id, cognome, nome }]
  var inCorso = false;

  function $(id) {
    return document.getElementById(id);
  }

  function nomeAutore(a) {
    return a.nome ? a.nome + ' ' + a.cognome : a.cognome;
  }

  /** Una richiesta alla volta: il secondo invio durante l'attesa e' ignorato. */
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

  // ------------------------------------------------------------ generi
  function caricaGeneri(selezionato) {
    return B.chiama('GET', '/api/v1/generi').then(function (r) {
      var sel = $('genereId');
      B.vuota(sel);
      sel.appendChild(B.el('option', { value: '', testo: 'Scegli il genere' }));
      if (r.ok) {
        r.dati.forEach(function (g) { sel.appendChild(B.el('option', { value: String(g.id), testo: g.nome })); });
      }
      if (selezionato) {
        sel.value = String(selezionato);
      }
    });
  }

  $('form-genere').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    esegui([$('crea-genere')], function () { return B.chiama('POST', '/api/v1/generi', { nome: $('genere-nome').value }); }, function (r) {
      if (r.ok) {
        $('form-genere').reset();
        B.avviso('ok', 'Genere creato: ' + r.dati.nome + '. È già scelto nella scheda del titolo.');
        caricaGeneri(r.dati.id);
        return;
      }
      if (r.dati && r.dati.codice === 'GENERE_GIA_PRESENTE') {
        B.erroreSulCampo($('form-genere'), 'genere-nome', 'Esiste già un genere con questo nome: sceglilo dall\'elenco.');
        return;
      }
      mostraErroreCampi($('form-genere'), r, { nome: 'genere-nome' });
    });
  });

  /** Mostra un errore con i nomi dei campi del server rimappati sugli id della pagina; i campi sconosciuti vanno nell'avviso. */
  function mostraErroreCampi(modulo, r, mappa) {
    if (r.stato === 400 && r.dati && r.dati.campi) {
      var copia = { stato: 400, dati: { campi: r.dati.campi.map(function (c) {
        // un elemento dell'elenco degli autori (autoreIds[0]) non e' un campo della pagina: il messaggio del validatore («deve essere
        // superiore a 0») non direbbe nulla, e va nell'avviso con parole sue
        var messaggio = c.campo.indexOf('autoreIds[') === 0 ? 'Uno degli autori scelti non è valido: toglilo e cercalo di nuovo.' : c.messaggio;
        return { campo: mappa && mappa[c.campo] ? mappa[c.campo] : c.campo, messaggio: messaggio };
      }) } };
      B.mostraErrore(modulo, copia);
      return;
    }
    B.mostraErrore(modulo, r);
  }

  // ------------------------------------------------------------ autori
  function disegnaAutoriScelti() {
    var lista = $('autori-scelti');
    B.vuota(lista);
    autoriScelti.forEach(function (a) {
      var togli = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'Togli',
        attr: { 'aria-label': 'Togli ' + nomeAutore(a) } });
      togli.addEventListener('click', function () {
        autoriScelti = autoriScelti.filter(function (x) { return x.id !== a.id; });
        disegnaAutoriScelti();
        $('autore-q').focus();
      });
      lista.appendChild(B.el('li', { classe: 'list-inline-item mb-1' }, [B.el('span', { classe: 'stato stato-info', testo: nomeAutore(a) }), togli]));
    });
    if (autoriScelti.length === 0) {
      lista.appendChild(B.el('li', { classe: 'text-muted', testo: 'Nessun autore scelto.' }));
    }
  }

  function aggiungiAutore(a) {
    if (!autoriScelti.some(function (x) { return x.id === a.id; })) {
      autoriScelti.push(a);
    }
    disegnaAutoriScelti();
    B.annuncia('Autore aggiunto: ' + nomeAutore(a));
  }

  function cercaAutori() {
    var q = $('autore-q').value.trim();
    var zona = $('autori-trovati');
    B.vuota(zona);
    B.pulisciErrori($('autoreIds'));
    if (q.length < 2) {
      B.erroreSulCampo($('form-titolo'), 'autore-q', 'Scrivi almeno 2 lettere del cognome.');
      return;
    }
    esegui([$('cerca-autore')], function () { return B.chiama('GET', '/api/v1/autori?q=' + encodeURIComponent(q)); }, function (r) {
      if (!r.ok) {
        B.avviso('err', B.messaggioErrore(r));
        return;
      }
      if (r.dati.length === 0) {
        zona.appendChild(B.el('li', { classe: 'form-text', testo: 'Nessun autore trovato: puoi crearlo con il modulo a sinistra.' }));
        return;
      }
      r.dati.forEach(function (a) {
        var b = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm w-100 text-start', testo: 'Aggiungi ' + nomeAutore(a) });
        b.addEventListener('click', function () { aggiungiAutore(a); });
        zona.appendChild(B.el('li', {}, [b]));
      });
    });
  }

  $('cerca-autore').addEventListener('click', cercaAutori);
  $('autore-q').addEventListener('keydown', function (e) {
    if (e.key === 'Enter') {
      e.preventDefault();
      cercaAutori();
    }
  });

  $('form-autore').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    esegui([$('crea-autore')], function () {
      return B.chiama('POST', '/api/v1/autori', { cognome: $('autore-cognome').value, nome: $('autore-nome').value });
    }, function (r) {
      if (r.ok) {
        $('form-autore').reset();
        aggiungiAutore(r.dati);
        B.avviso('ok', 'Autore creato e aggiunto al titolo: ' + nomeAutore(r.dati) + '.');
        return;
      }
      mostraErroreCampi($('form-autore'), r, { cognome: 'autore-cognome', nome: 'autore-nome' });
    });
  });

  // ------------------------------------------------------------ titolo
  function nuovoTitolo() {
    titoloAperto = null;
    autoriScelti = [];
    $('form-titolo').reset();
    B.pulisciErrori($('form-titolo'));
    $('t-titolo').textContent = 'Nuovo titolo';
    $('salva').textContent = 'Salva il titolo';
    B.vuota($('autori-trovati'));
    disegnaAutoriScelti();
    $('copie').classList.add('d-none');
    $('titolo').focus();
  }

  function apriTitolo(id) {
    return B.chiama('GET', '/api/v1/titoli/' + id).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var t = r.dati;
      titoloAperto = t;
      autoriScelti = t.autori.map(function (a) { return { id: a.id, cognome: a.cognome, nome: a.nome }; });
      B.pulisciErrori($('form-titolo'));
      $('titolo').value = t.titolo;
      $('isbn').value = t.isbn || '';
      $('editore').value = t.editore || '';
      $('annoPubblicazione').value = t.annoPubblicazione || '';
      $('genereId').value = t.genere ? String(t.genere.id) : '';
      $('t-titolo').textContent = 'Modifica: ' + t.titolo;
      $('salva').textContent = 'Salva le modifiche';
      B.vuota($('autori-trovati'));
      disegnaAutoriScelti();
      caricaCopie();
      B.annuncia('Titolo aperto: ' + t.titolo);
    });
  }

  function corpoTitolo() {
    var anno = $('annoPubblicazione').value;
    var genere = $('genereId').value;
    return {
      isbn: $('isbn').value,
      titolo: $('titolo').value,
      editore: $('editore').value,
      annoPubblicazione: anno === '' ? null : Number(anno),
      genereId: genere === '' ? null : Number(genere),
      autoreIds: autoriScelti.map(function (a) { return a.id; })
    };
  }

  $('form-titolo').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso) {
      return;
    }
    B.pulisciErrori(this);
    B.nascondiAvviso();
    var modifica = titoloAperto !== null;
    var richiesta = function () {
      return modifica ? B.chiama('PUT', '/api/v1/titoli/' + titoloAperto.id, corpoTitolo()) : B.chiama('POST', '/api/v1/titoli', corpoTitolo());
    };
    esegui([$('salva')], richiesta, function (r) {
      if (r.ok) {
        B.avviso('ok', modifica ? 'Modifiche salvate.' : 'Titolo creato. Ora puoi aggiungere le copie.');
        B.annuncia(modifica ? 'Modifiche salvate.' : 'Titolo creato.');
        apriTitolo(r.dati.id);
        return;
      }
      var codice = r.dati && r.dati.codice;
      if (codice === 'ISBN_GIA_PRESENTE') {
        B.erroreSulCampo($('form-titolo'), 'isbn', 'Esiste già un titolo con questo ISBN: cercalo e modificalo invece di crearne un altro.');
        B.avviso('err', 'Esiste già un titolo con questo ISBN.');
      } else if (codice === 'AUTORE_NON_TROVATO' || codice === 'GENERE_NON_TROVATO' || codice === 'TITOLO_NON_TROVATO') {
        B.avviso('err', B.messaggioErrore(r) + ' Cerca di nuovo e riprova.');
      } else {
        // i nomi dei campi di elenco (autoreIds[0]) non sono campi della pagina: il messaggio va nell'avviso
        mostraErroreCampi($('form-titolo'), r, null);
      }
    });
  });

  $('nuovo').addEventListener('click', nuovoTitolo);

  $('form-ricerca').addEventListener('submit', function (e) {
    e.preventDefault();
    B.pulisciErrori(this);
    B.nascondiAvviso();
    var q = $('q').value.trim();
    B.vuota($('risultati'));
    $('nessun-titolo').classList.add('d-none');
    esegui([$('cerca')], function () { return B.chiama('GET', '/api/v1/titoli?criterio=TITOLO&q=' + encodeURIComponent(q) + '&dimensione=20'); }, function (r) {
      if (!r.ok) {
        if (r.stato === 400) {
          B.erroreSulCampo($('form-ricerca'), 'q', 'Scrivi almeno una parola del titolo da cercare.');
        } else {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      $('nessun-titolo').classList.toggle('d-none', r.dati.contenuto.length > 0);
      r.dati.contenuto.forEach(function (t) {
        var b = B.el('button', { type: 'button', classe: 'btn btn-outline-primary w-100 text-start', testo: t.titolo + (t.annoPubblicazione ? ' (' + t.annoPubblicazione + ')' : '') });
        b.addEventListener('click', function () { apriTitolo(t.id); });
        $('risultati').appendChild(B.el('li', {}, [b]));
      });
      if (r.dati.totaleElementi > r.dati.contenuto.length) {
        $('risultati').appendChild(B.el('li', { classe: 'form-text', testo: 'Ci sono altri risultati: scrivi più parole per restringere.' }));
      }
    });
  });

  // ------------------------------------------------------------ copie
  function statoCopia(c) {
    if (c.ritirata) {
      return B.el('span', { classe: 'stato stato-neutro', testo: 'Ritirata dal servizio' });
    }
    return c.inPrestito ? B.el('span', { classe: 'stato stato-warn', testo: 'In prestito' }) : B.el('span', { classe: 'stato stato-ok', testo: 'In servizio' });
  }

  function caricaCopie() {
    return B.chiama('GET', '/api/v1/titoli/' + titoloAperto.id + '/copie').then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var corpo = $('righe-copie');
      B.vuota(corpo);
      r.dati.forEach(function (c) { corpo.appendChild(rigaCopia(c)); });
      $('nessuna-copia').classList.toggle('d-none', r.dati.length > 0);
      $('copie').classList.remove('d-none');
    });
  }

  function rigaCopia(c) {
    var azione = B.el('td', { classe: 'azioni', attr: { 'data-label': 'Azione' } });
    var motivo = '';
    var ritira = B.el('button', { type: 'button', classe: 'btn btn-outline-danger btn-sm', testo: 'Ritira dal servizio',
      disabled: c.ritirata || c.inPrestito, attr: { 'aria-describedby': 'motivo-copia-' + c.id } });
    if (c.ritirata) {
      motivo = 'Già ritirata: non torna in servizio.';
    } else if (c.inPrestito) {
      motivo = 'In prestito: prima si registra la restituzione al banco (se è danneggiata o smarrita, con «Danneggiato o smarrito»).';
    }
    azione.appendChild(ritira);
    azione.appendChild(B.el('span', { classe: 'form-text ms-2', testo: motivo, attr: { id: 'motivo-copia-' + c.id } }));
    ritira.addEventListener('click', function () { chiediRitiro(azione, c); });
    return B.el('tr', {}, [
      B.el('td', { classe: 'text-nowrap', testo: c.codiceInventario, attr: { 'data-label': 'Codice' } }),
      B.el('td', { classe: 'text-nowrap', attr: { 'data-label': 'Stato' } }, [statoCopia(c)]),
      azione
    ]);
  }

  /** Conferma nella pagina (nessuna finestra del browser): il ritiro e' definitivo. */
  function chiediRitiro(azione, c) {
    B.vuota(azione);
    var si = B.el('button', { type: 'button', classe: 'btn btn-danger btn-sm', testo: 'Sì, ritira la copia' });
    var no = B.el('button', { type: 'button', classe: 'btn btn-outline-primary btn-sm ms-1', testo: 'No' });
    azione.appendChild(B.el('span', { classe: 'fw-semibold me-2', testo: 'Ritirare ' + c.codiceInventario + '? Non torna in servizio.' }));
    azione.appendChild(si);
    azione.appendChild(no);
    si.focus();
    no.addEventListener('click', function () { caricaCopie(); });
    si.addEventListener('click', function () {
      esegui([si, no], function () { return B.chiama('POST', '/api/v1/copie/' + c.id + '/ritiro'); }, function (r) {
        if (r.ok) {
          B.avviso('ok', 'Copia ritirata: ' + c.codiceInventario + '.');
          B.annuncia('Copia ritirata.');
        } else {
          var codice = r.dati && r.dati.codice;
          if (codice === 'COPIA_CON_PRESTITO_APERTO') {
            B.avviso('err', 'La copia ' + c.codiceInventario + ' è in prestito: registra prima la restituzione al banco prestiti. Se è danneggiata o smarrita, nella restituzione spunta «Danneggiato o smarrito» e la copia sarà ritirata insieme.');
          } else if (codice === 'COPIA_RITIRATA') {
            B.avviso('warn', 'La copia ' + c.codiceInventario + ' era già stata ritirata (forse da un altro bibliotecario): non serve fare altro.');
          } else {
            B.avviso('err', B.messaggioErrore(r));
          }
        }
        caricaCopie();
      });
    });
  }

  $('form-copia').addEventListener('submit', function (e) {
    e.preventDefault();
    if (inCorso || titoloAperto === null) {
      return;
    }
    B.pulisciErrori(this);
    B.nascondiAvviso();
    esegui([$('aggiungi-copia')], function () {
      return B.chiama('POST', '/api/v1/titoli/' + titoloAperto.id + '/copie', { codiceInventario: $('codice-copia').value });
    }, function (r) {
      if (r.ok) {
        $('form-copia').reset();
        B.avviso('ok', 'Copia aggiunta: ' + r.dati.codiceInventario + '.');
        B.annuncia('Copia aggiunta.');
        caricaCopie();
        $('codice-copia').focus();
        return;
      }
      if (r.dati && r.dati.codice === 'CODICE_INVENTARIO_GIA_PRESENTE') {
        B.erroreSulCampo($('form-copia'), 'codice-copia', 'Questo codice di inventario esiste già (non conta se maiuscolo o minuscolo): scegline un altro.');
        return;
      }
      mostraErroreCampi($('form-copia'), r, { codiceInventario: 'codice-copia' });
    });
  });

  disegnaAutoriScelti();
  caricaGeneri(null).then(function () {
    var id = new URLSearchParams(window.location.search).get('id');
    if (id && /^[0-9]+$/.test(id)) {
      apriTitolo(id);
    }
  });
})();
