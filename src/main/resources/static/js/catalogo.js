/*
 * S-03 Catalogo: ricerca e risultati (UC-01, EP-20, EP-22). I parametri stanno nell'indirizzo (?criterio=&q=...): la ricerca
 * si puo' salvare, condividere e riaprire con «indietro». Nessun dato entra nella pagina come HTML.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-ricerca');
  var invio = document.getElementById('cerca');
  var DIMENSIONE = 20;
  var paginaCorrente = 0;

  function cercaPer() {
    return document.getElementById('criterio').value;
  }

  function aggiornaCampi() {
    var genere = cercaPer() === 'GENERE';
    document.getElementById('blocco-q').classList.toggle('d-none', genere);
    document.getElementById('blocco-genere').classList.toggle('d-none', !genere);
    var aiuto = document.getElementById('q-aiuto');
    aiuto.textContent = cercaPer() === 'ISBN'
      ? 'Un ISBN di 13 cifre, con o senza trattini.'
      : 'Si trovano anche le parole che iniziano così: «manz» trova «Manzoni».';
  }

  function parametri(pagina) {
    var q = [];
    q.push('criterio=' + encodeURIComponent(cercaPer()));
    var testo = document.getElementById('q').value.trim();
    if (cercaPer() !== 'GENERE' && testo) {
      q.push('q=' + encodeURIComponent(testo));
    }
    var genere = document.getElementById('genereId').value;
    if (cercaPer() === 'GENERE' && genere) {
      q.push('genereId=' + encodeURIComponent(genere));
    }
    if (document.getElementById('soloDisponibili').checked) {
      q.push('soloDisponibili=true');
    }
    q.push('ordina=' + encodeURIComponent(document.getElementById('ordina').value));
    q.push('pagina=' + pagina);
    return q.join('&');
  }

  function dagliIndirizzo() {
    var p = new URLSearchParams(window.location.search);
    if (p.get('criterio')) { document.getElementById('criterio').value = p.get('criterio'); }
    if (p.get('q')) { document.getElementById('q').value = p.get('q'); }
    if (p.get('genereId')) { document.getElementById('genereId').value = p.get('genereId'); }
    document.getElementById('soloDisponibili').checked = p.get('soloDisponibili') === 'true';
    if (p.get('ordina')) { document.getElementById('ordina').value = p.get('ordina'); }
    aggiornaCampi();
    return p.has('criterio') ? Number(p.get('pagina') || 0) : null;
  }

  function scheda(t) {
    var autori = t.autori.map(function (a) { return a.nome ? a.nome + ' ' + a.cognome : a.cognome; }).join(', ');
    var disponibili = t.copieDisponibili;
    var etichetta = disponibili > 0
      ? disponibili + ' di ' + t.copieInServizio + (t.copieInServizio === 1 ? ' copia disponibile' : ' copie disponibili')
      : (t.copieInServizio > 0 ? 'Nessuna copia disponibile (' + t.copieInServizio + ' in servizio)' : 'Nessuna copia in servizio');
    var dettagli = [t.editore, t.annoPubblicazione, t.genere ? t.genere.nome : null].filter(Boolean).join(' · ');
    return B.el('article', { classe: 'titolo-card' }, [
      B.el('h2', {}, [B.el('a', { href: '/catalogo/' + t.id, testo: t.titolo })]),
      B.el('p', { classe: 'mb-1', testo: autori || 'Autore non indicato' }),
      B.el('p', { classe: 'mb-2 text-muted', testo: dettagli }),
      B.el('span', { classe: 'stato ' + (disponibili > 0 ? 'stato-ok' : 'stato-warn'), testo: etichetta })
    ]);
  }

  function mostra(dati, pagina) {
    var zona = document.getElementById('risultati');
    B.vuota(zona);
    var conteggio = document.getElementById('conteggio');
    var ignorati = document.getElementById('ignorati');
    if (dati.terminiIgnorati && dati.terminiIgnorati.length) {
      ignorati.textContent = 'Non ho cercato: ' + dati.terminiIgnorati.map(function (t) { return '«' + t + '»'; }).join(', ')
        + '. I termini di meno di 3 lettere o molto comuni vengono ignorati.';
      ignorati.classList.remove('d-none');
    } else {
      ignorati.classList.add('d-none');
    }
    if (dati.totaleElementi === 0) {
      conteggio.textContent = 'Nessun titolo trovato';
      zona.appendChild(B.el('p', { testo: 'Prova a togliere i filtri, a cambiare il criterio o a scrivere meno parole.' }));
      document.getElementById('paginazione').classList.add('d-none');
      return;
    }
    conteggio.textContent = B.intero(dati.totaleElementi) + (dati.totaleElementi === 1 ? ' risultato' : ' risultati');
    dati.contenuto.forEach(function (t) { zona.appendChild(scheda(t)); });
    var nav = document.getElementById('paginazione');
    nav.classList.toggle('d-none', dati.totalePagine <= 1);
    document.getElementById('pag-stato').textContent = 'Pagina ' + (pagina + 1) + ' di ' + dati.totalePagine;
    document.getElementById('pag-prec').classList.toggle('disabled', pagina === 0);
    document.getElementById('pag-prec').firstElementChild.disabled = pagina === 0;
    document.getElementById('pag-succ').classList.toggle('disabled', pagina + 1 >= dati.totalePagine);
    document.getElementById('pag-succ').firstElementChild.disabled = pagina + 1 >= dati.totalePagine;
  }

  function cerca(pagina, aggiornaIndirizzo) {
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    B.disabilita(invio, true);
    paginaCorrente = pagina;
    var query = parametri(pagina);
    return B.chiama('GET', '/api/v1/titoli?' + query).then(function (r) {
      B.disabilita(invio, false);
      if (r.ok) {
        if (aggiornaIndirizzo) {
          window.history.pushState(null, '', '/catalogo?' + query);
        }
        mostra(r.dati, pagina);
        return;
      }
      B.vuota(document.getElementById('risultati'));
      document.getElementById('conteggio').textContent = '';
      document.getElementById('paginazione').classList.add('d-none');
      if (!B.gestisciComune(r)) {
        B.mostraErrore(modulo, r);
      }
    }).catch(function () {
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  document.getElementById('criterio').addEventListener('change', aggiornaCampi);
  modulo.addEventListener('submit', function (e) { e.preventDefault(); cerca(0, true); });
  document.getElementById('pag-prec').firstElementChild.addEventListener('click', function () { cerca(paginaCorrente - 1, true); });
  document.getElementById('pag-succ').firstElementChild.addEventListener('click', function () { cerca(paginaCorrente + 1, true); });
  window.addEventListener('popstate', function () { var p = dagliIndirizzo(); if (p !== null) { cerca(p, false); } });

  // elenco dei generi (EP-22); poi, se l'indirizzo ha gia' una ricerca, la si esegue
  B.chiama('GET', '/api/v1/generi').then(function (r) {
    var sel = document.getElementById('genereId');
    if (r.ok) {
      r.dati.forEach(function (g) { sel.appendChild(B.el('option', { value: String(g.id), testo: g.nome })); });
    }
    var p = dagliIndirizzo();
    if (p !== null) {
      cerca(p, false);
    }
  });
})();
