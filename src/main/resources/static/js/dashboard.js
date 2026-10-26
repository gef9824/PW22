/*
 * S-17 Dashboard amministrativa (UC-20, EP-51...EP-57). Nessuna libreria: i grafici sono SVG costruiti qui e ogni numero
 * e' scritto anche in testo (G-10, RNF-07). Si usa solo textContent: nessun dato entra nella pagina come HTML.
 * Una percentuale nulla (nessun prestito aperto, nessuna fascia conclusa) si mostra come "n.d.".
 */
(function () {
  'use strict';
  var B = window.Biblioteca;
  var SVG = 'http://www.w3.org/2000/svg';
  var MESI = ['gen', 'feb', 'mar', 'apr', 'mag', 'giu', 'lug', 'ago', 'set', 'ott', 'nov', 'dic'];
  var TIPI = { SALA_LETTURA: 'Sala lettura', SALA_STUDIO: 'Sala studio', SALA_GRUPPI: 'Sala per gruppi' };
  var MAX_MESI_CON_VALORI = 24;

  var modulo = document.getElementById('form-periodo');
  var aggiorna = document.getElementById('aggiorna');

  function intero(n) {
    return Number(n).toLocaleString('it-IT');
  }

  function percentuale(n) {
    return n === null || n === undefined ? 'n.d.' : Number(n).toLocaleString('it-IT', { minimumFractionDigits: 1, maximumFractionDigits: 1 }) + '%';
  }

  function etichettaMese(mese) {
    var parti = mese.split('-');
    return MESI[Number(parti[1]) - 1] + ' ' + parti[0].substring(2);
  }

  function testo(id, valore) {
    document.getElementById(id).textContent = valore;
  }

  function svg(nome, attributi) {
    var e = document.createElementNS(SVG, nome);
    Object.keys(attributi || {}).forEach(function (k) { e.setAttribute(k, attributi[k]); });
    return e;
  }

  /** Grafico a barre verticali di una serie mensile; i valori scritti sopra le barre se i mesi non sono troppi. */
  function graficoMensile(contenitore, serie, chiave, descrizione) {
    contenitore.textContent = '';
    var totale = serie.reduce(function (s, v) { return s + v[chiave]; }, 0);
    var massimo = Math.max.apply(null, serie.map(function (v) { return v[chiave]; }).concat([1]));
    var larghezza = 600, altezza = 220, margineSotto = 34, margineSopra = 22;
    var area = altezza - margineSotto - margineSopra;
    var passo = larghezza / serie.length;
    var conValori = serie.length <= MAX_MESI_CON_VALORI;
    var s = svg('svg', { viewBox: '0 0 ' + larghezza + ' ' + altezza, role: 'img', 'class': 'grafico-svg',
      'aria-label': descrizione + ': ' + intero(totale) + ' in totale su ' + serie.length + ' mesi. I valori di ogni mese sono nella tabella sotto il grafico.' });
    s.appendChild(svg('line', { x1: 0, y1: altezza - margineSotto, x2: larghezza, y2: altezza - margineSotto, 'class': 'g-asse' }));
    var ogni = Math.max(1, Math.ceil(serie.length / 12));
    serie.forEach(function (v, i) {
      var h = Math.round(area * v[chiave] / massimo);
      var x = i * passo + passo * 0.15;
      var l = passo * 0.7;
      s.appendChild(svg('rect', { x: x.toFixed(1), y: (altezza - margineSotto - h), width: l.toFixed(1), height: h, 'class': 'g-barra', 'aria-hidden': 'true' }));
      if (conValori) {
        var t = svg('text', { x: (x + l / 2).toFixed(1), y: altezza - margineSotto - h - 4, 'text-anchor': 'middle', 'class': 'g-valore' });
        t.textContent = v[chiave];
        s.appendChild(t);
      }
      if (i % ogni === 0) {
        var m = svg('text', { x: (x + l / 2).toFixed(1), y: altezza - 12, 'text-anchor': 'middle', 'class': 'g-mese' });
        m.textContent = etichettaMese(v.mese);
        s.appendChild(m);
      }
    });
    contenitore.appendChild(s);
  }

  function tabellaMensile(idCorpo, idDettagli, serie, chiave) {
    var corpo = document.getElementById(idCorpo);
    corpo.textContent = '';
    serie.forEach(function (v) {
      var riga = document.createElement('tr');
      var a = document.createElement('th');
      a.scope = 'row';
      a.className = 'fw-normal';
      a.textContent = etichettaMese(v.mese);
      var b = document.createElement('td');
      b.className = 'text-end';
      b.textContent = intero(v[chiave]);
      riga.appendChild(a);
      riga.appendChild(b);
      corpo.appendChild(riga);
    });
    // con molti mesi i valori non stanno nel grafico: la tabella si apre da sola
    document.getElementById(idDettagli).open = serie.length > MAX_MESI_CON_VALORI;
  }

  function occupazione(dati) {
    var lista = document.getElementById('l-occupazione');
    lista.textContent = '';
    dati.tipi.forEach(function (t) {
      var voce = document.createElement('li');
      voce.className = 'mb-3';
      var intestazione = document.createElement('div');
      intestazione.className = 'd-flex justify-content-between flex-wrap';
      var nome = document.createElement('strong');
      nome.textContent = TIPI[t.tipo] || t.tipo;
      var numeri = document.createElement('span');
      numeri.textContent = percentuale(t.occupazione) + ' (' + intero(t.fasceUtilizzate) + ' su ' + intero(t.fasceDisponibili) + ' fasce)';
      intestazione.appendChild(nome);
      intestazione.appendChild(numeri);
      var traccia = document.createElement('div');
      traccia.className = 'traccia';
      traccia.setAttribute('aria-hidden', 'true');
      var barra = document.createElement('div');
      barra.className = 'riempimento';
      barra.style.width = (t.occupazione === null ? 0 : Math.min(100, t.occupazione)) + '%';
      traccia.appendChild(barra);
      voce.appendChild(intestazione);
      voce.appendChild(traccia);
      lista.appendChild(voce);
    });
  }

  function titoli(dati) {
    var corpo = document.getElementById('tb-titoli');
    corpo.textContent = '';
    dati.titoli.forEach(function (t, i) {
      var riga = document.createElement('tr');
      [String(i + 1), t.titolo, intero(t.prestiti)].forEach(function (valore, k) {
        var cella = document.createElement(k === 0 ? 'th' : 'td');
        if (k === 0) {
          cella.scope = 'row';
        }
        if (k === 2) {
          cella.className = 'text-end';
        }
        cella.textContent = valore;
        riga.appendChild(cella);
      });
      corpo.appendChild(riga);
    });
    document.getElementById('titoli-vuoto').classList.toggle('d-none', dati.titoli.length > 0);
  }

  function parametri() {
    var q = [];
    ['da', 'a'].forEach(function (nome) {
      var v = document.getElementById(nome).value;
      if (v) {
        q.push(nome + '=' + encodeURIComponent(v));
      }
    });
    return q.length ? '?' + q.join('&') : '';
  }

  function carica() {
    B.pulisciErrori(modulo);
    B.nascondiAvviso();
    B.disabilita(aggiorna, true);
    var p = parametri();
    var base = B.URL.report + '/';
    return Promise.all([
      B.chiama('GET', base + 'utenti-attivi'),
      B.chiama('GET', base + 'prestiti-in-ritardo'),
      B.chiama('GET', base + 'mancata-presentazione' + p),
      B.chiama('GET', base + 'nuove-iscrizioni' + p),
      B.chiama('GET', base + 'prestiti-per-mese' + p),
      B.chiama('GET', base + 'occupazione' + p),
      B.chiama('GET', base + 'titoli-piu-prestati' + p)
    ]).then(function (r) {
      B.disabilita(aggiorna, false);
      var fallita = r.filter(function (x) { return !x.ok; })[0];
      if (fallita) {
        if (!B.gestisciComune(fallita)) {
          B.mostraErrore(modulo, fallita);
        }
        return;
      }
      testo('k-utenti-attivi', intero(r[0].dati.utentiAttivi));
      testo('k-utenti-attivi-nota', 'Dal ' + r[0].dati.da + ' al ' + r[0].dati.a);
      var rit = r[1].dati;
      testo('k-ritardo', intero(rit.inRitardo) + ' su ' + intero(rit.prestitiAperti));
      testo('k-ritardo-nota', percentuale(rit.percentuale) + ' dei prestiti aperti, al ' + rit.alla);
      var man = r[2].dati;
      testo('k-mancata', percentuale(man.tasso));
      testo('k-mancata-nota', intero(man.mancate) + ' mancate, ' + intero(man.utilizzate) + ' utilizzate');
      var isc = r[3].dati;
      testo('k-iscrizioni', intero(isc.mesi.reduce(function (s, m) { return s + m.nuove; }, 0)));
      // il periodo effettivo (anche quello predefinito) torna nei campi
      document.getElementById('da').value = r[4].dati.da;
      document.getElementById('a').value = r[4].dati.a;
      graficoMensile(document.getElementById('g-prestiti'), r[4].dati.mesi, 'prestiti', 'Prestiti per mese');
      tabellaMensile('tb-prestiti', 'd-prestiti', r[4].dati.mesi, 'prestiti');
      graficoMensile(document.getElementById('g-iscrizioni'), isc.mesi, 'nuove', 'Nuove iscrizioni per mese');
      tabellaMensile('tb-iscrizioni', 'd-iscrizioni', isc.mesi, 'nuove');
      occupazione(r[5].dati);
      titoli(r[6].dati);
    }).catch(function () {
      B.disabilita(aggiorna, false);
      B.avviso('err', 'Il server non risponde. Riprova tra poco.');
    });
  }

  modulo.addEventListener('submit', function (evento) {
    evento.preventDefault();
    carica();
  });
  carica();
})();
