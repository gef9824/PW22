/* S-02 Preiscrizione (UC-13, EP-05). */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-preiscrizione');
  var invio = modulo.querySelector('button[type="submit"]');

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    var dati = B.valori(modulo);
    if (dati.password !== dati.password2) {
      B.erroreSulCampo(modulo, 'password2', 'Le due password non coincidono.');
      B.avviso('err', 'Controlla i campi evidenziati.');
      document.getElementById('password2').focus();
      return;
    }
    delete dati.password2;
    B.disabilita(invio, true);
    B.chiama('POST', '/api/v1/preiscrizioni', dati).then(function (r) {
      if (r.ok) {
        modulo.classList.add('d-none');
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
      // i due 409 di RB-03 indicano anche il campo coinvolto; quanto digitato resta (G-05)
      var codice = r.dati && r.dati.codice;
      if (codice === 'CODICE_FISCALE_GIA_REGISTRATO') {
        B.erroreSulCampo(modulo, 'codiceFiscale', r.dati.messaggio);
      } else if (codice === 'EMAIL_GIA_REGISTRATA') {
        B.erroreSulCampo(modulo, 'email', r.dati.messaggio);
      }
    }).catch(function () {
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  });
})();
