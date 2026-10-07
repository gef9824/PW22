/*
 * S-07 I miei prestiti (UC-05; EP-36). Il ritardo e' scritto in parole, non solo col colore. L'avviso sul blocco usa la
 * stessa soglia di RB-10 (piu' di 15 giorni di ritardo) solo per il testo: il blocco vero lo applica il server al prestito.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var DIMENSIONE = 20;
  var GIORNI_PRIMA_DEL_BLOCCO = 15; // RB-10: dal 16° giorno di ritardo non si prendono nuovi libri
  var liste = {
    corso: { stato: 'IN_CORSO', zona: 'corso', vuoto: 'corso-vuoto', altri: 'altri-corso', conteggio: 'n-corso', pagina: 0 },
    storico: { stato: 'CONCLUSI', zona: 'storico', vuoto: 'storico-vuoto', altri: 'altri-storico', conteggio: 'n-storico', pagina: 0 }
  };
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

  function carica(chiave, aggiungi) {
    var l = liste[chiave];
    if (!aggiungi) {
      l.pagina = 0;
    }
    return B.chiama('GET', '/api/v1/me/prestiti?stato=' + l.stato + '&pagina=' + l.pagina + '&dimensione=' + DIMENSIONE).then(function (r) {
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          B.avviso('err', B.messaggioErrore(r));
        }
        return;
      }
      var zona = document.getElementById(l.zona);
      if (!aggiungi) {
        B.vuota(zona);
        if (chiave === 'corso') {
          maxRitardo = 0;
        }
      }
      r.dati.contenuto.forEach(function (p) {
        zona.appendChild(scheda(p, chiave === 'corso'));
        if (chiave === 'corso' && p.inRitardo) {
          maxRitardo = Math.max(maxRitardo, p.giorniDiRitardo);
        }
      });
      document.getElementById(l.vuoto).classList.toggle('d-none', r.dati.totaleElementi > 0);
      document.getElementById(l.altri).classList.toggle('d-none', l.pagina + 1 >= r.dati.totalePagine);
      document.getElementById(l.conteggio).textContent = '(' + r.dati.totaleElementi + ')';
      if (chiave === 'corso') {
        avvisoRitardo();
      }
    });
  }

  ['corso', 'storico'].forEach(function (chiave) {
    document.getElementById(liste[chiave].altri).addEventListener('click', function () {
      liste[chiave].pagina++;
      carica(chiave, true);
    });
  });

  Promise.all([carica('corso', false), carica('storico', false)]).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
