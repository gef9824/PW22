/*
 * S-13 Registrazione di un utente allo sportello (UC-14; EP-08, EP-09, EP-07). Lo stesso modulo, precompilato con ?id=N, serve
 * a correggere i dati (EP-09). La password provvisoria si mostra una sola volta, in questo elemento della pagina: non va mai
 * nell'indirizzo, in localStorage o sessionStorage, nei cookie o nella console; si svuota dal DOM quando si registra un altro
 * utente, quando si preme «nascondila» e quando si lascia la pagina (anche se il browser la tiene in memoria per «indietro»).
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var modulo = document.getElementById('form-utente');
  var invio = document.getElementById('invia');
  var idCorrezione = null;
  var inCorso = false;

  function $(id) {
    return document.getElementById(id);
  }

  function svuotaPassword() {
    $('password-provvisoria').textContent = '';
    $('blocco-password').classList.add('d-none');
  }

  function nascondiEsito() {
    svuotaPassword();
    $('esito').classList.add('d-none');
  }

  function dati() {
    return {
      nome: $('nome').value,
      cognome: $('cognome').value,
      dataNascita: $('dataNascita').value,
      codiceFiscale: $('codiceFiscale').value,
      email: $('email').value
    };
  }

  function compila(u) {
    $('nome').value = u.nome;
    $('cognome').value = u.cognome;
    $('dataNascita').value = u.dataNascita;
    $('codiceFiscale').value = u.codiceFiscale;
    $('email').value = u.email;
  }

  function errore(r) {
    var codice = r.dati && r.dati.codice;
    if (codice === 'CODICE_FISCALE_GIA_REGISTRATO' || codice === 'EMAIL_GIA_REGISTRATA') {
      // il messaggio e' quello del server (senza il dato); il suggerimento rimanda alla ricerca
      B.avviso('err', B.messaggioErrore(r));
      B.erroreSulCampo(modulo, codice === 'EMAIL_GIA_REGISTRATA' ? 'email' : 'codiceFiscale', B.messaggioErrore(r));
      $('suggerimento').classList.remove('d-none');
      B.annuncia(B.messaggioErrore(r));
      return;
    }
    B.mostraErrore(modulo, r);
    B.annuncia('Operazione non riuscita. ' + (r.stato === 400 ? 'Controlla i campi evidenziati.' : B.messaggioErrore(r)));
  }

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    if (inCorso) {
      return;
    }
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    $('suggerimento').classList.add('d-none');
    nascondiEsito();
    inCorso = true;
    B.disabilita(invio, true);
    var richiesta = idCorrezione === null
      ? B.chiama('POST', '/api/v1/utenti', dati())
      : B.chiama('PUT', '/api/v1/utenti/' + idCorrezione, dati());
    richiesta.then(function (r) {
      inCorso = false;
      B.disabilita(invio, false);
      if (!r.ok) {
        if (!B.gestisciComune(r)) {
          errore(r);
        }
        return;
      }
      if (idCorrezione !== null) {
        B.avviso('ok', 'Dati corretti.');
        B.annuncia('Dati corretti.');
        $('esito-nome').textContent = r.dati.nome + ' ' + r.dati.cognome;
        $('esito-tessera').textContent = '';
        $('t-esito').textContent = 'Dati salvati';
        $('blocco-password').classList.add('d-none');
        $('apri-scheda').setAttribute('href', '/utenti?id=' + r.dati.id);
        $('esito').classList.remove('d-none');
        $('esito').focus();
        return;
      }
      var u = r.dati.utente;
      $('t-esito').textContent = 'Utente registrato';
      $('esito-nome').textContent = u.nome + ' ' + u.cognome;
      $('esito-tessera').textContent = u.tessera.situazione === 'VALIDA'
        ? 'Tessera attiva, valida fino al ' + B.data(u.tessera.dataScadenza) + '.' : 'La tessera non è ancora attiva.';
      $('password-provvisoria').textContent = r.dati.passwordProvvisoria;
      $('blocco-password').classList.remove('d-none');
      $('apri-scheda').setAttribute('href', '/utenti?id=' + u.id);
      modulo.reset();
      $('esito').classList.remove('d-none');
      B.annuncia('Utente registrato. La password provvisoria è nel riquadro: annotala, non verrà più mostrata.');
      $('password-provvisoria').focus();
    }).catch(function () {
      inCorso = false;
      B.disabilita(invio, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  });

  $('nascondi-password').addEventListener('click', function () {
    svuotaPassword();
    B.annuncia('Password nascosta.');
    $('esito').focus();
  });

  // lasciando la pagina (collegamento, indietro, chiusura) la password non deve restare nel DOM neppure nella copia in memoria del browser
  window.addEventListener('pagehide', svuotaPassword);
  window.addEventListener('beforeunload', svuotaPassword);

  var id = new URLSearchParams(window.location.search).get('id');
  if (id && /^[0-9]+$/.test(id)) {
    idCorrezione = id;
    $('titolo-pagina').textContent = 'Correggi i dati di un utente';
    $('sottotitolo').textContent = 'Modifica i dati anagrafici. La tessera e la password non cambiano.';
    invio.textContent = 'Salva le correzioni';
    B.chiama('GET', '/api/v1/utenti/' + id).then(function (r) {
      if (r.ok) {
        compila(r.dati);
      } else if (!B.gestisciComune(r)) {
        B.avviso('err', B.messaggioErrore(r));
        B.disabilita(invio, true);
      }
    });
  }
})();
