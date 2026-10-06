/* S-18 Cambio della password (UC-21, EP-03; sessione con EP-04). */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-password');
  var invio = modulo.querySelector('button[type="submit"]');
  var obbligatorio = false;
  var ruoli = [];

  // Con la password provvisoria il cambio e' obbligatorio: la pagina lo dice e, a cambio avvenuto, prosegue.
  B.chiama('GET', '/api/v1/autenticazione/sessione').then(function (r) {
    if (r.ok && r.dati) {
      ruoli = r.dati.ruoli;
      if (r.dati.cambioPasswordRichiesto) {
        obbligatorio = true;
        document.getElementById('avviso-provvisoria').classList.remove('d-none');
      }
    } else if (r.stato === 401) {
      window.location.href = '/accesso?scaduta';
    }
  });

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    B.disabilita(invio, true);
    B.chiama('PUT', '/api/v1/autenticazione/password', B.valori(modulo)).then(function (r) {
      if (r.ok) {
        modulo.reset();
        document.getElementById('avviso-provvisoria').classList.add('d-none');
        if (obbligatorio) {
          window.location.href = B.paginaIniziale(ruoli);
          return;
        }
        B.disabilita(invio, false);
        var esito = document.getElementById('esito');
        esito.classList.remove('d-none');
        esito.focus();
        return;
      }
      B.disabilita(invio, false);
      if (B.gestisciComune(r)) {
        return;
      }
      B.mostraErrore(modulo, r);
      var codice = r.dati && r.dati.codice;
      if (codice === 'PASSWORD_ATTUALE_ERRATA') {
        B.erroreSulCampo(modulo, 'passwordAttuale', r.dati.messaggio);
      } else if (codice === 'PASSWORD_NON_CAMBIATA') {
        B.erroreSulCampo(modulo, 'passwordNuova', r.dati.messaggio);
      }
    }).catch(function () {
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  });
})();
