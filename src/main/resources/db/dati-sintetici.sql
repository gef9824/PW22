-- =====================================================================
-- Biblioteca Civica - PW22 - Dati sintetici per le prestazioni (RNF-05, V-07)
-- Volumi: 18.000 titoli, 25.000 copie, 3.500 iscritti (circa 1.200 attivi negli ultimi 12 mesi,
-- il 34%), 14.000 prestiti nell'ultimo anno, 12.000 prenotazioni in 90 giorni.
-- Da eseguire su uno schema appena creato (scripts/carica-database.ps1 -Dati sintetici).
-- E' deterministico: nessun uso di RAND(), quindi ogni caricamento da' gli stessi dati
-- (salvo lo spostamento delle date, relative al giorno di caricamento).
--
-- Account di prova (password di SVILUPPO  PasswordDemo1, hash BCrypt qui sotto):
--   admin@sintetici.example, bibliotecario@sintetici.example, operatore@sintetici.example
-- Tutti i dati, i nomi e i codici fiscali sono inventati.
-- =====================================================================

SET @oggi := CURDATE();
SET @ora  := NOW();
SET @pwd  := '$2a$10$bOpMR7Z.qBYIwKHuEuOtnuTysb7KHZh.MtRW9Asqil4UBAo6xISoC';
SET SESSION cte_max_recursion_depth = 100000;

CREATE TEMPORARY TABLE seq (n INT PRIMARY KEY);
INSERT INTO seq WITH RECURSIVE s (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM s WHERE n < 25000) SELECT n FROM s;

-- ---------------------------------------------------------------------
-- Personale per le prove di accesso
-- ---------------------------------------------------------------------
INSERT INTO utente (nome, cognome, data_nascita, codice_fiscale, email, password_hash) VALUES
  ('Admin',        'Sintetico', '1975-01-01', 'SINTADM000000001', 'admin@sintetici.example',        @pwd),
  ('Bibliotecario','Sintetico', '1980-01-01', 'SINTBIB000000001', 'bibliotecario@sintetici.example', @pwd),
  ('Operatore',    'Sintetico', '1990-01-01', 'SINTOPE000000001', 'operatore@sintetici.example',    @pwd);
INSERT INTO utente_ruolo (utente_id, ruolo_id)
SELECT u.id, r.id FROM utente u JOIN ruolo r ON r.nome = CASE
        WHEN u.codice_fiscale LIKE 'SINTADM%' THEN 'AMMINISTRATORE'
        WHEN u.codice_fiscale LIKE 'SINTBIB%' THEN 'BIBLIOTECARIO' ELSE 'OPERATORE' END;

-- ---------------------------------------------------------------------
-- Catalogo
-- ---------------------------------------------------------------------
INSERT INTO genere (nome)
SELECT ELT(n, 'Narrativa','Poesia','Ragazzi','Scienze','Storia','Filosofia','Arte','Musica','Cinema','Cucina',
              'Viaggi','Fumetti','Gialli','Fantascienza','Biografie','Economia','Diritto','Informatica','Sport','Religione')
FROM seq WHERE n <= 20;

INSERT INTO autore (cognome, nome)
SELECT ELT(1 + MOD(n * 7, 40), 'Rossi','Bianchi','Verdi','Neri','Gallo','Conti','Greco','Bruno','Costa','Fontana',
              'Moretti','Ferrari','Esposito','Romano','Colombo','Ricci','Marino','Giordano','Mancini','Barbieri',
              'Lombardi','Rinaldi','Caruso','Ferri','Santoro','Vitale','Leone','Longo','Martini','Serra',
              'Pellegrini','Palumbo','Sanna','Fabbri','Bianco','Basile','Villa','Parisi','De Luca','Monti'),
       ELT(1 + MOD(n * 11 + n DIV 40, 30), 'Marco','Luca','Giulia','Anna','Paolo','Sara','Elena','Andrea','Chiara','Davide',
              'Martina','Simone','Francesca','Matteo','Alessia','Stefano','Laura','Giovanni','Valentina','Roberto',
              'Federica','Antonio','Silvia','Lorenzo','Irene','Pietro','Claudia','Michele','Elisa','Fabio')
FROM seq WHERE n <= 7000;

INSERT INTO titolo (isbn, titolo, editore, anno_pubblicazione, genere_id)
SELECT IF(MOD(n, 5) = 0, NULL, CONCAT('9788', LPAD(n, 9, '0'))),
       CONCAT(ELT(1 + MOD(n, 12), 'Storia','Viaggio','Mistero','Segreto','Giardino','Ritorno','Notte','Mondo','Voce','Cammino','Memoria','Orizzonte'),
              ' ',
              ELT(1 + MOD(n DIV 12, 20), 'del mare','della montagna','di una famiglia','della citta','del tempo','di un secolo','della luce',
                     'del fiume','di primavera','della valle','del vento','di ferro','dell''isola','del bosco','della pianura',
                     'di cristallo','del lago','della frontiera','del silenzio','dei ricordi'),
              ' ',
              ELT(1 + MOD(n DIV 240, 15), 'antico','moderno','perduto','nascosto','infinito','lontano','nuovo','dimenticato',
                     'segreto','breve','grande','ultimo','primo','piccolo','eterno'),
              ' n. ', n),
       ELT(1 + MOD(n, 8), 'Editrice Civica','Edizioni del Borgo','Libreria Antica','Casa Editrice Nord','Edizioni Mediterraneo',
              'Stampa Moderna','Il Ponte','Edizioni dell''Arno'),
       1950 + MOD(n * 7, 75),
       1 + MOD(n * 3, 20)
FROM seq WHERE n <= 18000;

INSERT INTO titolo_autore (titolo_id, autore_id)
SELECT n, 1 + MOD(n * 13, 7000) FROM seq WHERE n <= 18000;
INSERT INTO titolo_autore (titolo_id, autore_id)
SELECT n, 1 + MOD(n * 29 + 5, 7000) FROM seq
WHERE n <= 18000 AND MOD(n, 4) = 0 AND MOD(n * 29 + 5, 7000) <> MOD(n * 13, 7000);

-- Le copie con numero oltre 24.750 (1%) sono ritirate dal servizio.
INSERT INTO copia (titolo_id, codice_inventario, ritirata)
SELECT IF(n <= 18000, n, 1 + MOD(n * 31, 18000)), CONCAT('INV-', LPAD(n, 6, '0')), n > 24750
FROM seq WHERE n <= 25000;

-- ---------------------------------------------------------------------
-- Utenti iscritti (3.500) e tessere
-- ---------------------------------------------------------------------
INSERT INTO utente (nome, cognome, data_nascita, codice_fiscale, email, password_hash, creato_il)
SELECT ELT(1 + MOD(n * 7, 30), 'Marco','Luca','Giulia','Anna','Paolo','Sara','Elena','Andrea','Chiara','Davide',
              'Martina','Simone','Francesca','Matteo','Alessia','Stefano','Laura','Giovanni','Valentina','Roberto',
              'Federica','Antonio','Silvia','Lorenzo','Irene','Pietro','Claudia','Michele','Elisa','Fabio'),
       ELT(1 + MOD(n * 13, 40), 'Rossi','Bianchi','Verdi','Neri','Gallo','Conti','Greco','Bruno','Costa','Fontana',
              'Moretti','Ferrari','Esposito','Romano','Colombo','Ricci','Marino','Giordano','Mancini','Barbieri',
              'Lombardi','Rinaldi','Caruso','Ferri','Santoro','Vitale','Leone','Longo','Martini','Serra',
              'Pellegrini','Palumbo','Sanna','Fabbri','Bianco','Basile','Villa','Parisi','De Luca','Monti'),
       DATE_SUB('2008-01-01', INTERVAL MOD(n * 37, 22000) DAY),
       CONCAT('SINT', LPAD(n, 12, '0')),
       CONCAT('utente', n, '@sintetici.example'),
       @pwd,
       @ora
FROM seq WHERE n <= 3500;

INSERT INTO utente_ruolo (utente_id, ruolo_id)
SELECT u.id, r.id FROM utente u JOIN ruolo r ON r.nome = 'UTENTE' WHERE u.codice_fiscale LIKE 'SINT0%';

-- Iscritti 1..1.200: attivi (prestiti nell'ultimo anno), iscritti da almeno 12 mesi, tessera rinnovata e valida.
-- Iscritti 1.201..3.200: tessera valida (un terzo rinnovata). 3.201..3.450: tessera scaduta. 3.451..3.500: in attesa.
-- Il numero dell'iscritto e' il numero nel codice fiscale (SINT000000000001 = 1).
INSERT INTO tessera (utente_id, stato, data_prima_attivazione, data_inizio_validita)
SELECT u.id, 'ATTIVA',
       DATE_SUB(t.inizio, INTERVAL t.mesi_prima MONTH),
       t.inizio
FROM (
  SELECT n,
         CASE WHEN n <= 3200 THEN DATE_SUB(@oggi, INTERVAL MOD(n * 53, 365) DAY)
              ELSE DATE_SUB(@oggi, INTERVAL 400 + MOD(n * 17, 600) DAY) END AS inizio,
         CASE WHEN n <= 1200 THEN 24
              WHEN n <= 3200 THEN IF(MOD(n, 3) = 0, 12, 0)
              ELSE IF(MOD(n, 2) = 0, 12, 0) END AS mesi_prima
  FROM seq WHERE n <= 3450
) t
JOIN utente u ON u.codice_fiscale = CONCAT('SINT', LPAD(t.n, 12, '0'));

INSERT INTO tessera (utente_id, stato)
SELECT u.id, 'IN_ATTESA' FROM seq
JOIN utente u ON u.codice_fiscale = CONCAT('SINT', LPAD(seq.n, 12, '0'))
WHERE seq.n BETWEEN 3451 AND 3500;

-- ---------------------------------------------------------------------
-- Prestiti: 14.000 nell'ultimo anno, dal piu' vecchio al piu' recente.
-- Utenti: 1.200 attivi a turno; copie: tutte diverse e non ritirate (nessun conflitto con RB-07).
-- Oltre 60 giorni fa: restituiti entro 1-34 giorni. Ultimi 30 giorni: l'86% e' ancora aperto.
-- Fra 31 e 60 giorni fa: il 3% e' ancora aperto (in ritardo).
-- ---------------------------------------------------------------------
INSERT INTO prestito (utente_id, copia_id, data_inizio, data_restituzione)
SELECT u.id, c.id,
       DATE_SUB(@oggi, INTERVAL p.giorni_fa DAY),
       CASE
         WHEN p.giorni_fa > 60 THEN DATE_ADD(DATE_SUB(@oggi, INTERVAL p.giorni_fa DAY), INTERVAL 1 + MOD(p.n * 17, 34) DAY)
         WHEN p.giorni_fa > 30 THEN IF(MOD(p.n, 33) = 0, NULL,
                                       DATE_ADD(DATE_SUB(@oggi, INTERVAL p.giorni_fa DAY), INTERVAL 1 + MOD(p.n * 17, 30) DAY))
         ELSE IF(MOD(p.n, 7) = 0 AND p.giorni_fa >= 1,
                 DATE_ADD(DATE_SUB(@oggi, INTERVAL p.giorni_fa DAY), INTERVAL LEAST(p.giorni_fa, 1 + MOD(p.n * 17, 25)) DAY),
                 NULL)
       END
FROM (
  SELECT n, FLOOR((14000 - n) * 365 / 14000) AS giorni_fa,
         1 + MOD(n * 37, 1200)   AS num_utente,
         1 + MOD(n * 7919, 24750) AS num_copia
  FROM seq WHERE n <= 14000
) p
JOIN utente u ON u.codice_fiscale = CONCAT('SINT', LPAD(p.num_utente, 12, '0'))
JOIN copia  c ON c.codice_inventario = CONCAT('INV-', LPAD(p.num_copia, 6, '0'));

-- ---------------------------------------------------------------------
-- Spazi: 40 posti di lettura, 20 posti di studio, 1 sala per gruppi (12 persone).
-- ---------------------------------------------------------------------
INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, CONCAT('L', LPAD(seq.n, 2, '0')), 1 FROM spazio sp JOIN seq ON seq.n <= 40 WHERE sp.tipo = 'SALA_LETTURA';
INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, CONCAT('S', LPAD(seq.n, 2, '0')), 1 FROM spazio sp JOIN seq ON seq.n <= 20 WHERE sp.tipo = 'SALA_STUDIO';
INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, 'G01', 12 FROM spazio sp WHERE sp.tipo = 'SALA_GRUPPI';

-- Gli id non sono consecutivi (INSERT ... SELECT): le 61 risorse si numerano da 0 a 60 in ordine di id.
CREATE TEMPORARY TABLE risorsa_idx (k INT PRIMARY KEY, id SMALLINT UNSIGNED NOT NULL);
INSERT INTO risorsa_idx SELECT ROW_NUMBER() OVER (ORDER BY id) - 1, id FROM risorsa;

-- ---------------------------------------------------------------------
-- Prenotazioni: 12.000 sui giorni di apertura (lunedi'-sabato) da 82 giorni fa a 7 giorni da oggi.
-- Ogni numero occupa una fascia e una risorsa diverse (610 fasce-risorsa per giorno: 10 ore x 61 risorse).
-- Fascia finita da piu' di 16 minuti: 80% utilizzata, 8% mancata presentazione, 12% annullata.
-- Fascia futura o in corso: 90% confermata, 10% annullata.
-- ---------------------------------------------------------------------
CREATE TEMPORARY TABLE giorno_aperto (idx INT PRIMARY KEY, data DATE NOT NULL);
INSERT INTO giorno_aperto
SELECT ROW_NUMBER() OVER (ORDER BY d) - 1, d
FROM (SELECT DATE_ADD(@oggi, INTERVAL n - 83 DAY) AS d FROM seq WHERE n <= 90) x
WHERE WEEKDAY(d) <> 6;
SET @slot_totali := (SELECT COUNT(*) * 610 FROM giorno_aperto);

INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il, check_in_il)
SELECT u.id, ri.id, p.inizio,
       p.stato,
       LEAST(@ora, TIMESTAMPADD(DAY, -(1 + MOD(p.n, 6)), p.inizio)),
       IF(p.stato = 'ANNULLATA', LEAST(@ora, TIMESTAMPADD(HOUR, -3, p.inizio)), NULL),
       IF(p.stato = 'UTILIZZATA', TIMESTAMPADD(MINUTE, MOD(p.n, 16), p.inizio), NULL)
FROM (
  SELECT q.n, q.indice_risorsa, q.inizio, q.num_utente,
         IF(TIMESTAMPADD(MINUTE, 16, q.inizio) <= @ora,
            CASE WHEN MOD(q.n, 25) < 20 THEN 'UTILIZZATA' WHEN MOD(q.n, 25) < 22 THEN 'MANCATA_PRESENTAZIONE' ELSE 'ANNULLATA' END,
            IF(MOD(q.n, 10) = 0, 'ANNULLATA', 'CONFERMATA')) AS stato
  FROM (
    SELECT s.n,
           MOD(s.slot, 61) AS indice_risorsa,
           TIMESTAMP(g.data, MAKETIME(9 + MOD(s.slot DIV 61, 10), 0, 0)) AS inizio,
           1 + MOD(s.n * 13, 3200) AS num_utente
    FROM (SELECT n, MOD(n * 7919, @slot_totali) AS slot FROM seq WHERE n <= 12000) s
    JOIN giorno_aperto g ON g.idx = s.slot DIV 610
  ) q
) p
JOIN risorsa_idx ri ON ri.k = p.indice_risorsa
JOIN utente u ON u.codice_fiscale = CONCAT('SINT', LPAD(p.num_utente, 12, '0'));

DROP TEMPORARY TABLE risorsa_idx;
DROP TEMPORARY TABLE giorno_aperto;
DROP TEMPORARY TABLE seq;
