/*
 * S-07 I miei prestiti (UC-05; EP-36). Il ritardo e' scritto in parole, non solo col colore. L'avviso sul blocco usa la
 * stessa soglia di RB-10 (piu' di 15 giorni di ritardo) solo per il testo: il blocco vero lo applica il server al prestito.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 20;
  var GIORNI_PRIMA_DEL_BLOCCO = 15; // RB-10: dal 16° giorno di ritardo non si prendono nuovi libri
  var maxRitardo = 0;

  function giorni(n) {
    return n + (n === 1 ? ' giorno' : ' giorni');
  }

  function scheda(p, inCorso) {
    var corpo = [
      B.el('h3', { classe: 'h6 mb-1', testo: p.copia.titolo.titolo }),
      B.el('p', { classe: 'mb-1 text-muted', testo: 'Copia ' + p.copia.codiceInventario })
    ];
    if (inCorso) {
      corpo.push(B.el('p', { classe: 'mb-1', testo: 'Preso il ' + B.data(p.dataInizio) + ' · da restituire entro il ' + B.data(p.dataScadenza) }));
      corpo.push(p.inRitardo
        ? B.el('span', { classe: 'stato stato-err', testo: 'In ritardo di ' + giorni(p.giorniDiRitardo) })
        : B.el('span', { classe: 'stato stato-ok', testo: 'Nei tempi' }));
    } else {
      corpo.push(B.el('p', { classe: 'mb-0', testo: 'Dal ' + B.data(p.dataInizio) + ' al ' + B.data(p.dataRestituzione) }));
    }
    return B.el('article', { classe: 'titolo-card' }, corpo);
  }

  function avvisoRitardo() {
    var a = document.getElementById('avviso-ritardo');
    if (maxRitardo > GIORNI_PRIMA_DEL_BLOCCO) {
      a.className = 'alert alert-err';
      a.textContent = 'Hai un prestito in ritardo da ' + giorni(maxRitardo) + ': finché non lo restituisci non puoi prendere nuovi libri.';
    } else if (maxRitardo > 0) {
      a.className = 'alert alert-warn';
      a.textContent = 'Hai un prestito in ritardo da ' + giorni(maxRitardo) + '. Se il ritardo supera i '
        + GIORNI_PRIMA_DEL_BLOCCO + ' giorni non potrai prendere nuovi libri: restituiscilo allo sportello.';
    } else {
      a.className = 'alert d-none';
      a.textContent = '';
    }
  }

  var caricaInCorso = B.elencoPaginato({
    url: function (pagina) { return B.URL.mePrestiti + '?stato=IN_CORSO&pagina=' + pagina + '&dimensione=' + DIMENSIONE; },
    zona: 'corso',
    vuoto: 'corso-vuoto',
    altri: 'altri-corso',
    riga: function (p) { return scheda(p, true); },
    dopo: function (r, aggiungi) {
      if (!aggiungi) {
        maxRitardo = 0;
      }
      r.dati.contenuto.forEach(function (p) {
        if (p.inRitardo) {
          maxRitardo = Math.max(maxRitardo, p.giorniDiRitardo);
        }
      });
      document.getElementById('n-corso').textContent = '(' + r.dati.totaleElementi + ')';
      avvisoRitardo();
    }
  });

  var caricaConclusi = B.elencoPaginato({
    url: function (pagina) { return B.URL.mePrestiti + '?stato=CONCLUSI&pagina=' + pagina + '&dimensione=' + DIMENSIONE; },
    zona: 'storico',
    vuoto: 'storico-vuoto',
    altri: 'altri-storico',
    riga: function (p) { return scheda(p, false); },
    dopo: function (r) { document.getElementById('n-storico').textContent = '(' + r.dati.totaleElementi + ')'; }
  });

  Promise.all([caricaInCorso(false), caricaConclusi(false)]).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
