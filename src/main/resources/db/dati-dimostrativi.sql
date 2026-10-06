-- =====================================================================
-- Biblioteca Civica - PW22 - Dati dimostrativi (RNF-05, V-07)
-- Pochi dati leggibili per le demo. Da eseguire su uno schema appena creato
-- (scripts/carica-database.ps1 -Dati dimostrativi). I giorni sono relativi alla data
-- di caricamento: prestiti in ritardo, tessere in scadenza e prenotazioni restano
-- coerenti con "oggi" nel momento in cui si carica lo script.
--
-- ATTENZIONE: tutti gli account hanno la password di SVILUPPO  PasswordDemo1
-- (hash BCrypt qui sotto). Sono account fittizi: non usare mai questa password altrove.
-- Codici fiscali, e-mail (dominio .example), ISBN e nomi sono inventati.
-- =====================================================================

SET @oggi := CURDATE();
SET @ora  := NOW();
SET @pwd  := '$2a$10$bOpMR7Z.qBYIwKHuEuOtnuTysb7KHZh.MtRW9Asqil4UBAo6xISoC';

-- ---------------------------------------------------------------------
-- Personale (1 amministratore, 5 bibliotecari, 2 operatori) e utenti
-- ---------------------------------------------------------------------
INSERT INTO utente (nome, cognome, data_nascita, codice_fiscale, email, password_hash) VALUES
  ('Anna',     'Moretti',   '1975-03-12', 'DEMOADM000000001', 'anna.moretti@biblioteca.example',     @pwd),
  ('Bruno',    'Santoro',   '1980-07-21', 'DEMOBIB000000001', 'bruno.santoro@biblioteca.example',    @pwd),
  ('Carla',    'Vitale',    '1983-11-02', 'DEMOBIB000000002', 'carla.vitale@biblioteca.example',     @pwd),
  ('Dario',    'Ferri',     '1979-01-30', 'DEMOBIB000000003', 'dario.ferri@biblioteca.example',      @pwd),
  ('Emma',     'Caruso',    '1988-05-17', 'DEMOBIB000000004', 'emma.caruso@biblioteca.example',      @pwd),
  ('Fabio',    'Leone',     '1990-09-09', 'DEMOBIB000000005', 'fabio.leone@biblioteca.example',      @pwd),
  ('Gloria',   'Marino',    '1992-04-25', 'DEMOOPE000000001', 'gloria.marino@biblioteca.example',    @pwd),
  ('Hugo',     'Rinaldi',   '1995-12-14', 'DEMOOPE000000002', 'hugo.rinaldi@biblioteca.example',     @pwd),
  ('Giulia',   'Ferrari',   '1990-02-10', 'DEMOUTE000000001', 'giulia.ferrari@utenti.example',       @pwd),
  ('Marco',    'Esposito',  '1985-06-18', 'DEMOUTE000000002', 'marco.esposito@utenti.example',       @pwd),
  ('Sara',     'Romano',    '1992-09-03', 'DEMOUTE000000003', 'sara.romano@utenti.example',          @pwd),
  ('Luca',     'Colombo',   '1978-12-01', 'DEMOUTE000000004', 'luca.colombo@utenti.example',         @pwd),
  ('Elena',    'Ricci',     '1969-04-22', 'DEMOUTE000000005', 'elena.ricci@utenti.example',          @pwd),
  ('Paolo',    'Greco',     '2001-08-15', 'DEMOUTE000000006', 'paolo.greco@utenti.example',          @pwd),
  ('Chiara',   'Bruno',     '1998-01-27', 'DEMOUTE000000007', 'chiara.bruno@utenti.example',         @pwd),
  ('Andrea',   'Gallo',     '1960-10-05', 'DEMOUTE000000008', 'andrea.gallo@utenti.example',         @pwd),
  ('Francesca','Conti',     '1987-03-19', 'DEMOUTE000000009', 'francesca.conti@utenti.example',      @pwd),
  ('Davide',   'Mancini',   '1996-07-07', 'DEMOUTE000000010', 'davide.mancini@utenti.example',       @pwd),
  ('Martina',  'Costa',     '2003-11-30', 'DEMOUTE000000011', 'martina.costa@utenti.example',        @pwd),
  ('Simone',   'Fontana',   '1972-05-08', 'DEMOUTE000000012', 'simone.fontana@utenti.example',       @pwd);

INSERT INTO utente_ruolo (utente_id, ruolo_id)
SELECT u.id, r.id
FROM utente u
JOIN ruolo r ON r.nome = CASE
        WHEN u.codice_fiscale LIKE 'DEMOADM%' THEN 'AMMINISTRATORE'
        WHEN u.codice_fiscale LIKE 'DEMOBIB%' THEN 'BIBLIOTECARIO'
        WHEN u.codice_fiscale LIKE 'DEMOOPE%' THEN 'OPERATORE'
        ELSE 'UTENTE' END;

-- Tessere: Paolo e Chiara sono in attesa (preiscrizione); Andrea e Francesca scadute;
-- Marco scade fra 10 giorni; gli altri hanno una tessera valida. Il personale non ha la tessera.
INSERT INTO tessera (utente_id, stato, data_prima_attivazione, data_inizio_validita)
SELECT u.id, 'ATTIVA', t.prima, t.inizio
FROM utente u
JOIN (
  SELECT 'DEMOUTE000000001' AS cf, DATE_SUB(@oggi, INTERVAL 200 DAY) AS prima, DATE_SUB(@oggi, INTERVAL 200 DAY) AS inizio
  UNION ALL SELECT 'DEMOUTE000000002', DATE_SUB(@oggi, INTERVAL 800 DAY),
                    DATE_SUB(DATE_ADD(@oggi, INTERVAL 10 DAY), INTERVAL 12 MONTH)   -- scade fra 10 giorni (rinnovata)
  UNION ALL SELECT 'DEMOUTE000000003', DATE_SUB(@oggi, INTERVAL 120 DAY), DATE_SUB(@oggi, INTERVAL 120 DAY)
  UNION ALL SELECT 'DEMOUTE000000004', DATE_SUB(@oggi, INTERVAL 300 DAY), DATE_SUB(@oggi, INTERVAL 300 DAY)
  UNION ALL SELECT 'DEMOUTE000000005', DATE_SUB(@oggi, INTERVAL 150 DAY), DATE_SUB(@oggi, INTERVAL 150 DAY)
  UNION ALL SELECT 'DEMOUTE000000008', DATE_SUB(@oggi, INTERVAL 900 DAY), DATE_SUB(@oggi, INTERVAL 400 DAY)  -- scaduta
  UNION ALL SELECT 'DEMOUTE000000009', DATE_SUB(@oggi, INTERVAL 700 DAY),
                    DATE_SUB(DATE_SUB(@oggi, INTERVAL 12 MONTH), INTERVAL 1 DAY)    -- scaduta ieri
  UNION ALL SELECT 'DEMOUTE000000010', DATE_SUB(@oggi, INTERVAL 60 DAY),  DATE_SUB(@oggi, INTERVAL 60 DAY)
  UNION ALL SELECT 'DEMOUTE000000011', DATE_SUB(@oggi, INTERVAL 30 DAY),  DATE_SUB(@oggi, INTERVAL 30 DAY)
  UNION ALL SELECT 'DEMOUTE000000012', DATE_SUB(@oggi, INTERVAL 500 DAY), DATE_SUB(@oggi, INTERVAL 250 DAY)
) t ON t.cf = u.codice_fiscale;

INSERT INTO tessera (utente_id, stato)
SELECT id, 'IN_ATTESA' FROM utente WHERE codice_fiscale IN ('DEMOUTE000000006', 'DEMOUTE000000007');

-- ---------------------------------------------------------------------
-- Catalogo: 4 generi, 12 autori, 12 titoli, 27 copie (INV-000027 e' ritirata)
-- ---------------------------------------------------------------------
INSERT INTO genere (nome) VALUES ('Narrativa'), ('Poesia'), ('Ragazzi'), ('Scienze');

INSERT INTO autore (cognome, nome) VALUES
  ('Manzoni', 'Alessandro'), ('Calvino', 'Italo'), ('Eco', 'Umberto'), ('Levi', 'Primo'),
  ('Morante', 'Elsa'), ('Alighieri', 'Dante'), ('Verga', 'Giovanni'), ('Pirandello', 'Luigi'),
  ('Ginzburg', 'Natalia'), ('Collodi', 'Carlo'), ('Levi-Montalcini', 'Rita'), ('Rovelli', 'Carlo');

-- ISBN inventati (13 cifre) solo per la dimostrazione.
INSERT INTO titolo (isbn, titolo, editore, anno_pubblicazione, genere_id)
SELECT t.isbn, t.titolo, t.editore, t.anno, g.id
FROM (
  SELECT '9788800000011' AS isbn, 'I promessi sposi' AS titolo, 'Editrice Civica' AS editore, 1840 AS anno, 'Narrativa' AS genere
  UNION ALL SELECT '9788800000028', 'Il barone rampante',          'Editrice Civica', 1957, 'Narrativa'
  UNION ALL SELECT '9788800000035', 'Il nome della rosa',          'Editrice Civica', 1980, 'Narrativa'
  UNION ALL SELECT '9788800000042', 'Se questo è un uomo',         'Editrice Civica', 1947, 'Narrativa'
  UNION ALL SELECT '9788800000059', 'La storia',                   'Editrice Civica', 1974, 'Narrativa'
  UNION ALL SELECT '9788800000066', 'La divina commedia',          'Editrice Civica', 1472, 'Poesia'
  UNION ALL SELECT '9788800000073', 'I Malavoglia',                'Editrice Civica', 1881, 'Narrativa'
  UNION ALL SELECT '9788800000080', 'Il fu Mattia Pascal',         'Editrice Civica', 1904, 'Narrativa'
  UNION ALL SELECT '9788800000097', 'Lessico famigliare',          'Editrice Civica', 1963, 'Narrativa'
  UNION ALL SELECT '9788800000103', 'Le avventure di Pinocchio',   'Editrice Civica', 1883, 'Ragazzi'
  UNION ALL SELECT '9788800000110', 'Elogio dell''imperfezione',   'Editrice Civica', 1987, 'Scienze'
  UNION ALL SELECT '9788800000127', 'Sei lezioni di fisica',       'Editrice Civica', 2014, 'Scienze'
) t JOIN genere g ON g.nome = t.genere;

INSERT INTO titolo_autore (titolo_id, autore_id)
SELECT ti.id, a.id
FROM (
  SELECT '9788800000011' AS isbn, 'Manzoni' AS cognome
  UNION ALL SELECT '9788800000028', 'Calvino'
  UNION ALL SELECT '9788800000035', 'Eco'
  UNION ALL SELECT '9788800000042', 'Levi'
  UNION ALL SELECT '9788800000059', 'Morante'
  UNION ALL SELECT '9788800000066', 'Alighieri'
  UNION ALL SELECT '9788800000073', 'Verga'
  UNION ALL SELECT '9788800000080', 'Pirandello'
  UNION ALL SELECT '9788800000097', 'Ginzburg'
  UNION ALL SELECT '9788800000103', 'Collodi'
  UNION ALL SELECT '9788800000110', 'Levi-Montalcini'
  UNION ALL SELECT '9788800000127', 'Rovelli'
) x
JOIN titolo ti ON ti.isbn = x.isbn
JOIN autore a  ON a.cognome = x.cognome;

-- Copie: da INV-000001 a INV-000027, due o tre per titolo.
INSERT INTO copia (titolo_id, codice_inventario, ritirata)
SELECT ti.id, CONCAT('INV-', LPAD(c.n, 6, '0')), c.ritirata
FROM (
  SELECT 1 n, '9788800000011' isbn, 0 ritirata UNION ALL SELECT 2, '9788800000011', 0 UNION ALL SELECT 3, '9788800000011', 0
  UNION ALL SELECT 4, '9788800000028', 0 UNION ALL SELECT 5, '9788800000028', 0
  UNION ALL SELECT 6, '9788800000035', 0 UNION ALL SELECT 7, '9788800000035', 0 UNION ALL SELECT 8, '9788800000035', 0
  UNION ALL SELECT 9, '9788800000042', 0 UNION ALL SELECT 10, '9788800000042', 0
  UNION ALL SELECT 11, '9788800000059', 0 UNION ALL SELECT 12, '9788800000059', 0
  UNION ALL SELECT 13, '9788800000066', 0 UNION ALL SELECT 14, '9788800000066', 0
  UNION ALL SELECT 15, '9788800000073', 0 UNION ALL SELECT 16, '9788800000073', 0
  UNION ALL SELECT 17, '9788800000080', 0 UNION ALL SELECT 18, '9788800000080', 0
  UNION ALL SELECT 19, '9788800000097', 0 UNION ALL SELECT 20, '9788800000097', 0
  UNION ALL SELECT 21, '9788800000103', 0 UNION ALL SELECT 22, '9788800000103', 0 UNION ALL SELECT 23, '9788800000103', 0
  UNION ALL SELECT 24, '9788800000110', 0 UNION ALL SELECT 25, '9788800000110', 0
  UNION ALL SELECT 26, '9788800000127', 0 UNION ALL SELECT 27, '9788800000127', 1
) c JOIN titolo ti ON ti.isbn = c.isbn;

-- ---------------------------------------------------------------------
-- Prestiti (data_scadenza e copia_in_prestito sono colonne generate)
-- ---------------------------------------------------------------------
-- Ogni riga: utente (CF), copia (inventario), giorni fa dell'inizio, giorni fa della restituzione (NULL = aperto).
CREATE TEMPORARY TABLE prestito_demo (cf CHAR(16), inv VARCHAR(20), inizio_giorni_fa INT, restituzione_giorni_fa INT);
INSERT INTO prestito_demo VALUES
  -- Giulia: un prestito aperto e due chiusi
  ('DEMOUTE000000001', 'INV-000002',  10, NULL), ('DEMOUTE000000001', 'INV-000005', 150, 130), ('DEMOUTE000000001', 'INV-000010',  90,  70),
  -- Marco: due aperti
  ('DEMOUTE000000002', 'INV-000007',   5, NULL), ('DEMOUTE000000002', 'INV-000013',  12, NULL),
  -- Sara: 5 prestiti aperti (limite RB-08), nessuno in ritardo
  ('DEMOUTE000000003', 'INV-000001',   3, NULL), ('DEMOUTE000000003', 'INV-000004',   8, NULL), ('DEMOUTE000000003', 'INV-000009',  12, NULL),
  ('DEMOUTE000000003', 'INV-000015',  20, NULL), ('DEMOUTE000000003', 'INV-000021',  25, NULL),
  -- Luca: un prestito scaduto da 5 giorni (in ritardo, non bloccato) e uno regolare
  ('DEMOUTE000000004', 'INV-000017',  35, NULL), ('DEMOUTE000000004', 'INV-000019',   7, NULL),
  -- Elena: prestito scaduto da 20 giorni (ritardo oltre 15: bloccata, RB-10)
  ('DEMOUTE000000005', 'INV-000024',  50, NULL),
  -- Andrea (tessera scaduta): storico restituito
  ('DEMOUTE000000008', 'INV-000011', 400, 380), ('DEMOUTE000000008', 'INV-000022', 380, 360),
  -- Simone: storico distribuito nei mesi (per i report); uno restituito in ritardo
  ('DEMOUTE000000012', 'INV-000003', 330, 320), ('DEMOUTE000000012', 'INV-000006', 290, 275), ('DEMOUTE000000012', 'INV-000008', 250, 215),
  ('DEMOUTE000000012', 'INV-000012', 210, 200), ('DEMOUTE000000012', 'INV-000014', 170, 160), ('DEMOUTE000000012', 'INV-000016', 130, 120),
  ('DEMOUTE000000012', 'INV-000018',  95,  80), ('DEMOUTE000000012', 'INV-000020',  60,  45), ('DEMOUTE000000012', 'INV-000023',  40,  28),
  -- Davide e Martina: un prestito restituito ciascuno
  ('DEMOUTE000000010', 'INV-000025',  45,  30), ('DEMOUTE000000011', 'INV-000026',  20,  10);

INSERT INTO prestito (utente_id, copia_id, data_inizio, data_restituzione)
SELECT u.id, c.id, DATE_SUB(@oggi, INTERVAL p.inizio_giorni_fa DAY),
       IF(p.restituzione_giorni_fa IS NULL, NULL, DATE_SUB(@oggi, INTERVAL p.restituzione_giorni_fa DAY))
FROM prestito_demo p
JOIN utente u ON u.codice_fiscale = p.cf
JOIN copia  c ON c.codice_inventario = p.inv;
DROP TEMPORARY TABLE prestito_demo;

-- ---------------------------------------------------------------------
-- Spazi: 40 posti in sala lettura, 20 in sala studio, 1 risorsa (12 persone) per la sala gruppi
-- (gli spazi sono gia' nello schema)
-- ---------------------------------------------------------------------
CREATE TEMPORARY TABLE seq (n INT PRIMARY KEY);
SET SESSION cte_max_recursion_depth = 10000;
INSERT INTO seq WITH RECURSIVE s (n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM s WHERE n < 40) SELECT n FROM s;

INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, CONCAT('L', LPAD(seq.n, 2, '0')), 1 FROM spazio sp JOIN seq ON seq.n <= 40 WHERE sp.tipo = 'SALA_LETTURA';
INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, CONCAT('S', LPAD(seq.n, 2, '0')), 1 FROM spazio sp JOIN seq ON seq.n <= 20 WHERE sp.tipo = 'SALA_STUDIO';
INSERT INTO risorsa (spazio_id, codice, capienza)
SELECT sp.id, 'G01', 12 FROM spazio sp WHERE sp.tipo = 'SALA_GRUPPI';
DROP TEMPORARY TABLE seq;

-- Un posto chiuso per manutenzione (RF-SAL-06)
UPDATE risorsa SET attiva = FALSE WHERE codice = 'L40';

-- ---------------------------------------------------------------------
-- Prenotazioni: giorni di apertura (lunedi'-sabato) prima e dopo oggi
-- ---------------------------------------------------------------------
SET @p1 := IF(WEEKDAY(DATE_SUB(@oggi, INTERVAL 1 DAY)) = 6, DATE_SUB(@oggi, INTERVAL 2 DAY), DATE_SUB(@oggi, INTERVAL 1 DAY));
SET @p2 := IF(WEEKDAY(DATE_SUB(@p1, INTERVAL 1 DAY)) = 6, DATE_SUB(@p1, INTERVAL 2 DAY), DATE_SUB(@p1, INTERVAL 1 DAY));
SET @p3 := IF(WEEKDAY(DATE_SUB(@p2, INTERVAL 1 DAY)) = 6, DATE_SUB(@p2, INTERVAL 2 DAY), DATE_SUB(@p2, INTERVAL 1 DAY));
SET @f1 := IF(WEEKDAY(DATE_ADD(@oggi, INTERVAL 1 DAY)) = 6, DATE_ADD(@oggi, INTERVAL 2 DAY), DATE_ADD(@oggi, INTERVAL 1 DAY));
SET @f2 := IF(WEEKDAY(DATE_ADD(@f1, INTERVAL 1 DAY)) = 6, DATE_ADD(@f1, INTERVAL 2 DAY), DATE_ADD(@f1, INTERVAL 1 DAY));

-- giorno: 'p1'..'p3' = giorni di apertura precedenti, 'f1','f2' = successivi; ora = ora piena della fascia
CREATE TEMPORARY TABLE pren_demo (cf CHAR(16), codice_risorsa VARCHAR(20), giorno CHAR(2), ora INT, stato VARCHAR(25));
INSERT INTO pren_demo VALUES
  -- Davide: 4 prenotazioni non annullate nello stesso giorno (limite RB-15) e una annullata
  ('DEMOUTE000000010', 'L01', 'f1',  9, 'CONFERMATA'), ('DEMOUTE000000010', 'L01', 'f1', 10, 'CONFERMATA'),
  ('DEMOUTE000000010', 'L01', 'f1', 11, 'CONFERMATA'), ('DEMOUTE000000010', 'L01', 'f1', 12, 'CONFERMATA'),
  ('DEMOUTE000000010', 'L01', 'f1', 15, 'ANNULLATA'),
  -- Martina: sala gruppi e un posto in sala studio
  ('DEMOUTE000000011', 'G01', 'f1', 14, 'CONFERMATA'), ('DEMOUTE000000011', 'S05', 'f2', 10, 'CONFERMATA'),
  -- Marco: una confermata e una annullata
  ('DEMOUTE000000002', 'S07', 'f2', 16, 'CONFERMATA'), ('DEMOUTE000000002', 'L12', 'f2', 17, 'ANNULLATA'),
  -- Giulia: utilizzata, mancata presentazione, annullata (giorni passati)
  ('DEMOUTE000000001', 'L10', 'p1', 10, 'UTILIZZATA'), ('DEMOUTE000000001', 'L10', 'p2', 11, 'MANCATA_PRESENTAZIONE'),
  ('DEMOUTE000000001', 'S03', 'p1', 15, 'ANNULLATA'),
  -- Simone: storico recente (per occupazione e mancata presentazione)
  ('DEMOUTE000000012', 'L20', 'p1', 9, 'UTILIZZATA'), ('DEMOUTE000000012', 'L21', 'p2', 9, 'UTILIZZATA'),
  ('DEMOUTE000000012', 'S10', 'p3', 14, 'UTILIZZATA'), ('DEMOUTE000000012', 'G01', 'p3', 16, 'MANCATA_PRESENTAZIONE'),
  -- Sara e Luca: utilizzate nei giorni scorsi
  ('DEMOUTE000000003', 'L30', 'p1', 12, 'UTILIZZATA'), ('DEMOUTE000000004', 'S15', 'p2', 18, 'UTILIZZATA');

INSERT INTO prenotazione (utente_id, risorsa_id, inizio_fascia, stato, creata_il, annullata_il, check_in_il)
SELECT u.id, r.id, TIMESTAMP(g.data, MAKETIME(d.ora, 0, 0)), d.stato,
       TIMESTAMP(DATE_SUB(g.data, INTERVAL 2 DAY), MAKETIME(d.ora, 0, 0)),
       IF(d.stato = 'ANNULLATA', TIMESTAMP(DATE_SUB(g.data, INTERVAL 1 DAY), MAKETIME(d.ora, 0, 0)), NULL),
       IF(d.stato = 'UTILIZZATA', TIMESTAMP(g.data, MAKETIME(d.ora, 5, 0)), NULL)
FROM pren_demo d
JOIN utente u   ON u.codice_fiscale = d.cf
JOIN risorsa r  ON r.codice = d.codice_risorsa
JOIN (
  SELECT 'p1' AS giorno, @p1 AS data UNION ALL SELECT 'p2', @p2 UNION ALL SELECT 'p3', @p3
  UNION ALL SELECT 'f1', @f1 UNION ALL SELECT 'f2', @f2
) g ON g.giorno = d.giorno
;
DROP TEMPORARY TABLE pren_demo;
