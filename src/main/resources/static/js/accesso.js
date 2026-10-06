/* S-01 Accesso (UC-18, EP-01). */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-accesso');
  var invio = modulo.querySelector('button[type="submit"]');

  if (window.location.search.indexOf('scaduta') >= 0) {
    B.avviso('info2', 'La sessione è scaduta. Accedi di nuovo.');
  }

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    B.disabilita(invio, true);
    B.chiama('POST', '/api/v1/autenticazione/accesso', B.valori(modulo)).then(function (r) {
      if (r.ok) {
        // password provvisoria: prima si cambia (A-04); altrimenti ogni ruolo va alla sua pagina iniziale (G-04)
        window.location.href = r.dati.cambioPasswordRichiesto ? '/password' : B.paginaIniziale(r.dati.ruoli);
        return;
      }
      B.disabilita(invio, false);
      B.mostraErrore(modulo, r);
    }).catch(function () {
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  });
})();
