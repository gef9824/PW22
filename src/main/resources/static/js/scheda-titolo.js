/* S-04 Scheda del titolo (UC-01, EP-21). Il numero del titolo e' l'ultimo pezzo del percorso. */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var id = window.location.pathname.split('/').pop();

  function testo(idElemento, valore) {
    document.getElementById(idElemento).textContent = valore || '—';
  }

  B.chiama('GET', B.URL.titoli + '/' + encodeURIComponent(id)).then(function (r) {
    if (r.ok) {
      var t = r.dati;
      document.title = t.titolo + ' – Biblioteca Civica';
      testo('titolo', t.titolo);
      testo('autori', t.autori.map(function (a) { return a.nome ? a.nome + ' ' + a.cognome : a.cognome; }).join(', '));
      testo('editore', t.editore);
      testo('anno', t.annoPubblicazione);
      testo('isbn', t.isbn);
      testo('genere', t.genere ? t.genere.nome : null);
      var d = t.copieDisponibili;
      var etichetta = document.getElementById('disponibilita');
      etichetta.textContent = d > 0 ? d + (d === 1 ? ' copia disponibile' : ' copie disponibili') : 'Nessuna copia disponibile';
      etichetta.classList.add(d > 0 ? 'stato-ok' : 'stato-warn');
      var inPrestito = t.copieInServizio - d;
      document.getElementById('copie').textContent = t.copieInServizio === 0
        ? 'Nessuna copia in servizio.'
        : t.copieInServizio + ' copie in servizio' + (inPrestito > 0 ? ', ' + inPrestito + ' in prestito' : '') + '.';
      document.getElementById('scheda').classList.remove('d-none');
      return;
    }
    if (r.stato === 404) {
      document.title = 'Titolo inesistente – Biblioteca Civica';
      testo('titolo', 'Titolo inesistente');
      document.getElementById('non-trovato').classList.remove('d-none');
      return;
    }
    if (!B.gestisciComune(r)) {
      B.avviso('err', B.messaggioErrore(r));
    }
  }).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });
})();
