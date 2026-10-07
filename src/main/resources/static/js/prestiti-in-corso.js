/*
 * S-10 Prestiti in corso e in ritardo (UC-06; EP-35). Due viste dello stesso elenco: tutti gli aperti e solo quelli in ritardo.
 * Il ritardo e' scritto in parole; «bloccato» compare oltre i 15 giorni (RB-10) e solo come testo: la regola e' del server.
 * Sui telefoni la tabella diventa un elenco di schede (G-07).
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 20;
  var GIORNI_PRIMA_DEL_BLOCCO = 15;
  var stato = 'APERTI';
  var pagina = 0;

  function cella(etichetta, contenuto) {
    var td = B.el('td', { attr: { 'data-label': etichetta } });
    if (typeof contenuto === 'string') {
      td.textContent = contenuto;
    } else {
      td.appendChild(contenuto);
    }
    return td;
  }

  function riga(p) {
    var ritardo = p.inRitardo
      ? B.el('span', {}, [
        B.el('span', { classe: 'stato stato-err', testo: 'In ritardo di ' + p.giorniDiRitardo + (p.giorniDiRitardo === 1 ? ' giorno' : ' giorni') }),
        p.giorniDiRitardo > GIORNI_PRIMA_DEL_BLOCCO ? B.el('span', { classe: 'stato stato-err ms-1', testo: 'Utente bloccato' }) : ''])
      : B.el('span', { classe: 'stato stato-ok', testo: 'Nei tempi' });
    return B.el('tr', {}, [
      cella('Utente', p.utente.nome + ' ' + p.utente.cognome),
      cella('Titolo', p.copia.titolo.titolo),
      cella('Copia', p.copia.codiceInventario),
      cella('Preso il', B.data(p.dataInizio)),
      cella('Scadenza', B.data(p.dataScadenza)),
      cella('Ritardo', ritardo)
    ]);
  }

  function carica(aggiungi) {
    if (!aggiungi) {
      pagina = 0;
    }
    B.nascondiAvviso();
    return B.chiama('GET', '/api/v1/prestiti?stato=' + stato + '&pagina=' + pagina + '&dimensione=' + DIMENSIONE).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var corpo = document.getElementById('righe');
      if (!aggiungi) {
        B.vuota(corpo);
      }
      r.dati.contenuto.forEach(function (p) { corpo.appendChild(riga(p)); });
      var vuoto = document.getElementById('vuoto');
      vuoto.textContent = stato === 'IN_RITARDO' ? 'Nessun prestito in ritardo.' : 'Nessun prestito aperto.';
      vuoto.classList.toggle('d-none', r.dati.totaleElementi > 0);
      document.getElementById(stato === 'IN_RITARDO' ? 'n-ritardo' : 'n-aperti').textContent = '(' + B.intero(r.dati.totaleElementi) + ')';
      document.getElementById('altri').classList.toggle('d-none', pagina + 1 >= r.dati.totalePagine);
      B.annuncia(B.intero(r.dati.totaleElementi) + (r.dati.totaleElementi === 1 ? ' prestito' : ' prestiti') + (stato === 'IN_RITARDO' ? ' in ritardo' : ' aperti'));
    }).catch(function () {
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  function scegli(nuovo) {
    stato = nuovo;
    document.getElementById('scheda-aperti').setAttribute('aria-selected', String(nuovo === 'APERTI'));
    document.getElementById('scheda-ritardo').setAttribute('aria-selected', String(nuovo === 'IN_RITARDO'));
    document.getElementById('scheda-aperti').classList.toggle('active', nuovo === 'APERTI');
    document.getElementById('scheda-ritardo').classList.toggle('active', nuovo === 'IN_RITARDO');
    return carica(false);
  }

  // le due schede condividono il pannello: la scelta cambia solo il filtro e ricarica l'elenco
  document.getElementById('scheda-aperti').addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); scegli('APERTI'); });
  document.getElementById('scheda-ritardo').addEventListener('click', function (e) { e.preventDefault(); e.stopPropagation(); scegli('IN_RITARDO'); });
  document.getElementById('altri').addEventListener('click', function () { pagina++; carica(true); });

  // il conteggio dei ritardi si legge subito, senza cambiare la scheda attiva
  B.chiama('GET', '/api/v1/prestiti?stato=IN_RITARDO&pagina=0&dimensione=1').then(function (r) {
    if (r.ok) {
      document.getElementById('n-ritardo').textContent = '(' + B.intero(r.dati.totaleElementi) + ')';
    }
  });
  carica(false);
})();
