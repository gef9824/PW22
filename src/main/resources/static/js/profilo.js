/*
 * S-08 Il mio profilo (UC-17; EP-12, EP-13). Dati anagrafici in sola lettura; si modifica solo l'email (API-12).
 * Lo stato della tessera e' sempre scritto in parole: il colore del bordo e dell'etichetta lo accompagna soltanto.
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-email');
  var invio = document.getElementById('salva');

  var SITUAZIONI = {
    VALIDA: ['Valida', 'stato-ok', 'valida'],
    SCADUTA: ['Scaduta', 'stato-err', 'scaduta'],
    IN_ATTESA: ['In attesa di attivazione', 'stato-warn', 'attesa'],
    ASSENTE: ['Nessuna tessera', 'stato-neutro', '']
  };

  function mostra(p) {
    var t = p.tessera;
    var s = SITUAZIONI[t.situazione] || [t.situazione, 'stato-neutro', ''];
    var etichetta = document.getElementById('tessera-stato');
    etichetta.textContent = s[0];
    etichetta.className = 'stato ' + s[1];
    var card = document.getElementById('tessera');
    card.classList.remove('valida', 'scaduta', 'attesa');
    if (s[2]) {
      card.classList.add(s[2]);
    }
    var testo;
    switch (t.situazione) {
      case 'VALIDA': testo = 'Valida fino al ' + B.data(t.dataScadenza) + '. Iscritto dal ' + B.data(t.dataPrimaAttivazione) + '.'; break;
      case 'SCADUTA': testo = 'Scaduta il ' + B.data(t.dataScadenza) + ': per prendere libri e prenotare serve il rinnovo allo sportello.'; break;
      case 'IN_ATTESA': testo = 'Passa allo sportello con un documento per attivarla.'; break;
      default: testo = 'Non hai ancora una tessera: passa allo sportello.';
    }
    document.getElementById('tessera-testo').textContent = testo;
    document.getElementById('nome').textContent = p.nome;
    document.getElementById('cognome').textContent = p.cognome;
    document.getElementById('dataNascita').textContent = B.data(p.dataNascita);
    document.getElementById('codiceFiscale').textContent = p.codiceFiscale;
    document.getElementById('email').value = p.email;
  }

  B.chiama('GET', '/api/v1/me/profilo').then(function (r) {
    if (r.ok) {
      mostra(r.dati);
    } else if (!B.gestisciComune(r)) {
      B.avviso('err', B.messaggioErrore(r));
    }
  }).catch(function () {
    B.avviso('err', 'Il server non risponde. Riprova tra poco.');
  });

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    document.getElementById('esito').classList.add('d-none');
    B.disabilita(invio, true);
    B.chiama('PUT', '/api/v1/me/profilo', { email: document.getElementById('email').value }).then(function (r) {
      B.disabilita(invio, false);
      if (r.ok) {
        mostra(r.dati);
        var esito = document.getElementById('esito');
        esito.classList.remove('d-none');
        esito.focus();
        return;
      }
      if (B.gestisciComune(r)) {
        return;
      }
      if (r.dati && r.dati.codice === 'EMAIL_GIA_REGISTRATA') {
        B.erroreSulCampo(modulo, 'email', r.dati.messaggio);
        document.getElementById('email').focus();
        return;
      }
      B.mostraErrore(modulo, r);
    }).catch(function () {
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  });
})();
