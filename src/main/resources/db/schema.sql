-- =====================================================================
-- Biblioteca Civica - PW22 - Schema del database (passo 2.2)
-- DBMS: MySQL 8.0.16 o successivo (necessario per far rispettare i CHECK)
-- Motore: InnoDB, set di caratteri utf8mb4
-- Convenzioni: nomi in italiano, snake_case, tabelle al singolare,
--              chiavi surrogate INT UNSIGNED, nessuna cancellazione fisica
--              (ON DELETE RESTRICT; si usano i flag attivo/ritirata/attiva).
-- Le date di business sono DATE; gli istanti (fasce, check-in) sono DATETIME
-- in ora locale Europe/Rome, fornita dall'applicazione (Clock), mai da NOW().
-- =====================================================================

CREATE DATABASE IF NOT EXISTS biblioteca
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;
USE biblioteca;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS prenotazione, risorsa, spazio, prestito, copia,
                     titolo_autore, titolo, autore, genere, tessera,
                     utente_ruolo, utente, ruolo;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------
-- Tesseramento e sicurezza
-- ---------------------------------------------------------------------

CREATE TABLE ruolo (
  id    TINYINT UNSIGNED NOT NULL AUTO_INCREMENT,
  nome  VARCHAR(20)      NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_ruolo_nome (nome),
  CONSTRAINT ck_ruolo_nome CHECK (nome IN ('UTENTE','OPERATORE','BIBLIOTECARIO','AMMINISTRATORE'))
) ENGINE=InnoDB;

CREATE TABLE utente (
  id                        INT UNSIGNED NOT NULL AUTO_INCREMENT,
  nome                      VARCHAR(60)  NOT NULL,
  cognome                   VARCHAR(60)  NOT NULL,
  data_nascita              DATE         NOT NULL,
  codice_fiscale            CHAR(16)     NOT NULL,                      -- RB-03
  email                     VARCHAR(254) NOT NULL,                      -- RB-03
  password_hash             VARCHAR(100) NOT NULL,                      -- RNF-01 (BCrypt)
  cambio_password_richiesto BOOLEAN      NOT NULL DEFAULT FALSE,        -- RB-02, RF-UTE-05/09
  attivo                    BOOLEAN      NOT NULL DEFAULT TRUE,         -- niente cancellazione fisica
  creato_il                 DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_utente_cf    (codice_fiscale),
  UNIQUE KEY uq_utente_email (email),
  KEY ix_utente_cognome_nome (cognome, nome),                           -- RF-UTE-06
  CONSTRAINT ck_utente_cf    CHECK (REGEXP_LIKE(codice_fiscale, '^[A-Z0-9]{16}$', 'c')),
  CONSTRAINT ck_utente_email CHECK (email LIKE '%_@_%._%')
) ENGINE=InnoDB;

CREATE TABLE utente_ruolo (
  utente_id INT UNSIGNED     NOT NULL,
  ruolo_id  TINYINT UNSIGNED NOT NULL,
  PRIMARY KEY (utente_id, ruolo_id),
  KEY ix_utente_ruolo_ruolo (ruolo_id),
  CONSTRAINT fk_ur_utente FOREIGN KEY (utente_id) REFERENCES utente (id) ON DELETE RESTRICT,
  CONSTRAINT fk_ur_ruolo  FOREIGN KEY (ruolo_id)  REFERENCES ruolo (id)  ON DELETE RESTRICT
) ENGINE=InnoDB;

-- Una tessera per utente al massimo (0..1: il personale puo' non averla).
-- "Valida" <=> stato = 'ATTIVA' AND :oggi <= data_scadenza.  "Scaduta" e' calcolata.
-- data_scadenza e' l'ultimo giorno di validita' (incluso): 12 mesi dopo l'inizio.
CREATE TABLE tessera (
  id                      INT UNSIGNED NOT NULL AUTO_INCREMENT,
  utente_id               INT UNSIGNED NOT NULL,
  stato                   ENUM('IN_ATTESA','ATTIVA') NOT NULL DEFAULT 'IN_ATTESA',
  data_prima_attivazione  DATE NULL,    -- non cambia con i rinnovi (KPI nuove iscrizioni)
  data_inizio_validita    DATE NULL,    -- inizio dell'ultimo periodo di 12 mesi (RB-04): attivazione; rinnovo di tessera scaduta = data del rinnovo; rinnovo di tessera valida = scadenza precedente (puo' essere una data futura)
  data_scadenza           DATE GENERATED ALWAYS AS (DATE_ADD(data_inizio_validita, INTERVAL 12 MONTH)) STORED,
  creata_il               DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uq_tessera_utente (utente_id),
  KEY ix_tessera_prima_attivazione (data_prima_attivazione),
  CONSTRAINT fk_tessera_utente FOREIGN KEY (utente_id) REFERENCES utente (id) ON DELETE RESTRICT,
  CONSTRAINT ck_tessera_coerenza CHECK (
       (stato = 'IN_ATTESA' AND data_prima_attivazione IS NULL AND data_inizio_validita IS NULL)
    OR (stato = 'ATTIVA'    AND data_prima_attivazione IS NOT NULL AND data_inizio_validita IS NOT NULL
                            AND data_inizio_validita >= data_prima_attivazione)
  )
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Catalogo
-- ---------------------------------------------------------------------

CREATE TABLE genere (
  id    SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
  nome  VARCHAR(60)       NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_genere_nome (nome)
) ENGINE=InnoDB;

CREATE TABLE autore (
  id       INT UNSIGNED NOT NULL AUTO_INCREMENT,
  cognome  VARCHAR(80)  NOT NULL,
  nome     VARCHAR(80)  NULL,
  PRIMARY KEY (id),
  KEY ix_autore_cognome_nome (cognome, nome),
  FULLTEXT KEY ft_autore (cognome, nome)                                -- RF-CAT-01, RNF-05
) ENGINE=InnoDB;

CREATE TABLE titolo (
  id                  INT UNSIGNED      NOT NULL AUTO_INCREMENT,
  isbn                CHAR(13)          NULL,                           -- RB-05: NULL ammesso, UNIQUE
  titolo              VARCHAR(255)      NOT NULL,
  editore             VARCHAR(120)      NULL,
  anno_pubblicazione  SMALLINT UNSIGNED NULL,
  genere_id           SMALLINT UNSIGNED NOT NULL,
  PRIMARY KEY (id),
  UNIQUE KEY uq_titolo_isbn (isbn),
  KEY ix_titolo_genere (genere_id),
  FULLTEXT KEY ft_titolo (titolo),                                      -- RF-CAT-01, RNF-05
  CONSTRAINT fk_titolo_genere FOREIGN KEY (genere_id) REFERENCES genere (id) ON DELETE RESTRICT,
  CONSTRAINT ck_titolo_isbn   CHECK (isbn IS NULL OR isbn REGEXP '^[0-9]{13}$'),
  CONSTRAINT ck_titolo_anno   CHECK (anno_pubblicazione IS NULL OR anno_pubblicazione BETWEEN 1450 AND 2100)
) ENGINE=InnoDB;

CREATE TABLE titolo_autore (
  titolo_id INT UNSIGNED NOT NULL,
  autore_id INT UNSIGNED NOT NULL,
  PRIMARY KEY (titolo_id, autore_id),
  KEY ix_ta_autore (autore_id),
  CONSTRAINT fk_ta_titolo FOREIGN KEY (titolo_id) REFERENCES titolo (id) ON DELETE RESTRICT,
  CONSTRAINT fk_ta_autore FOREIGN KEY (autore_id) REFERENCES autore (id) ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE copia (
  id                  INT UNSIGNED NOT NULL AUTO_INCREMENT,
  titolo_id           INT UNSIGNED NOT NULL,
  codice_inventario   VARCHAR(20)  NOT NULL,                            -- RB-05
  ritirata            BOOLEAN      NOT NULL DEFAULT FALSE,              -- RB-06
  PRIMARY KEY (id),
  UNIQUE KEY uq_copia_inventario (codice_inventario),
  KEY ix_copia_titolo_ritirata (titolo_id, ritirata),
  CONSTRAINT fk_copia_titolo FOREIGN KEY (titolo_id) REFERENCES titolo (id) ON DELETE RESTRICT
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Prestiti
-- ---------------------------------------------------------------------

-- Prestito aperto <=> data_restituzione IS NULL.
-- RB-07 (un solo prestito aperto per copia): UNIQUE su colonna generata, perche'
-- MySQL non ha indici parziali. In MySQL piu' NULL in una UNIQUE sono ammessi,
-- quindi i prestiti chiusi non confliggono.
CREATE TABLE prestito (
  id                INT UNSIGNED NOT NULL AUTO_INCREMENT,
  utente_id         INT UNSIGNED NOT NULL,
  copia_id          INT UNSIGNED NOT NULL,
  data_inizio       DATE         NOT NULL,
  data_scadenza     DATE GENERATED ALWAYS AS (DATE_ADD(data_inizio, INTERVAL 30 DAY)) STORED,   -- RB-09
  data_restituzione DATE         NULL,
  copia_in_prestito INT UNSIGNED GENERATED ALWAYS AS (IF(data_restituzione IS NULL, copia_id, NULL)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uq_prestito_copia_aperto (copia_in_prestito),                                      -- RB-07
  KEY ix_prestito_utente_restituzione (utente_id, data_restituzione),                           -- RB-08, RB-10
  KEY ix_prestito_copia_restituzione  (copia_id, data_restituzione),                            -- RB-06
  KEY ix_prestito_inizio              (data_inizio, utente_id, copia_id),                       -- KPI
  KEY ix_prestito_ritardo             (data_restituzione, data_scadenza),                       -- RF-PRE-04, KPI
  CONSTRAINT fk_prestito_utente FOREIGN KEY (utente_id) REFERENCES utente (id) ON DELETE RESTRICT,
  CONSTRAINT fk_prestito_copia  FOREIGN KEY (copia_id)  REFERENCES copia (id)  ON DELETE RESTRICT,
  CONSTRAINT ck_prestito_date   CHECK (data_restituzione IS NULL OR data_restituzione >= data_inizio)
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Spazi
-- ---------------------------------------------------------------------

CREATE TABLE spazio (
  id    TINYINT UNSIGNED NOT NULL AUTO_INCREMENT,
  nome  VARCHAR(60)      NOT NULL,
  tipo  ENUM('SALA_LETTURA','SALA_STUDIO','SALA_GRUPPI') NOT NULL,   -- RB-12: la modalita' deriva dal tipo
  PRIMARY KEY (id),
  UNIQUE KEY uq_spazio_nome (nome)
) ENGINE=InnoDB;

-- Risorsa prenotabile: un posto (sala lettura, sala studio) oppure l'intera sala per gruppi.
CREATE TABLE risorsa (
  id         SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
  spazio_id  TINYINT UNSIGNED  NOT NULL,
  codice     VARCHAR(20)       NOT NULL,
  capienza   SMALLINT UNSIGNED NOT NULL DEFAULT 1,                   -- persone (12 per la sala gruppi)
  attiva     BOOLEAN           NOT NULL DEFAULT TRUE,                -- RF-SAL-06
  PRIMARY KEY (id),
  UNIQUE KEY uq_risorsa_codice (spazio_id, codice),
  CONSTRAINT fk_risorsa_spazio FOREIGN KEY (spazio_id) REFERENCES spazio (id) ON DELETE RESTRICT,
  CONSTRAINT ck_risorsa_capienza CHECK (capienza >= 1)
) ENGINE=InnoDB;

-- La fascia non e' un'entita': e' l'istante di inizio (durata fissa di un'ora, RB-13).
-- RB-16 (una sola prenotazione confermata/utilizzata per risorsa e fascia): UNIQUE sulla
-- colonna generata slot_occupato, che vale 1 solo per CONFERMATA e UTILIZZATA.
CREATE TABLE prenotazione (
  id             INT UNSIGNED NOT NULL AUTO_INCREMENT,
  utente_id      INT UNSIGNED NOT NULL,
  risorsa_id     SMALLINT UNSIGNED NOT NULL,
  inizio_fascia  DATETIME NOT NULL,
  stato          ENUM('CONFERMATA','ANNULLATA','UTILIZZATA','MANCATA_PRESENTAZIONE') NOT NULL DEFAULT 'CONFERMATA',
  creata_il      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  annullata_il   DATETIME NULL,
  check_in_il    DATETIME NULL,
  slot_occupato  TINYINT GENERATED ALWAYS AS (IF(stato IN ('CONFERMATA','UTILIZZATA'), 1, NULL)) STORED,
  PRIMARY KEY (id),
  UNIQUE KEY uq_prenotazione_slot (risorsa_id, inizio_fascia, slot_occupato),                   -- RB-16
  KEY ix_prenotazione_utente_fascia (utente_id, inizio_fascia),                                 -- RB-15, RF-SAL-03
  KEY ix_prenotazione_stato_fascia  (stato, inizio_fascia, utente_id),                          -- job RB-19, KPI
  KEY ix_prenotazione_fascia_risorsa (inizio_fascia, risorsa_id),                               -- disponibilita'
  CONSTRAINT fk_pren_utente  FOREIGN KEY (utente_id)  REFERENCES utente (id)  ON DELETE RESTRICT,
  CONSTRAINT fk_pren_risorsa FOREIGN KEY (risorsa_id) REFERENCES risorsa (id) ON DELETE RESTRICT,
  CONSTRAINT ck_pren_fascia CHECK (                                                             -- RB-13
        MINUTE(inizio_fascia) = 0 AND SECOND(inizio_fascia) = 0
    AND HOUR(inizio_fascia) BETWEEN 9 AND 18
    AND WEEKDAY(inizio_fascia) <> 6),
  CONSTRAINT ck_pren_stato_istanti CHECK (
       (stato = 'CONFERMATA'            AND annullata_il IS NULL     AND check_in_il IS NULL)
    OR (stato = 'ANNULLATA'             AND annullata_il IS NOT NULL AND check_in_il IS NULL)
    OR (stato = 'UTILIZZATA'            AND annullata_il IS NULL     AND check_in_il IS NOT NULL)
    OR (stato = 'MANCATA_PRESENTAZIONE' AND annullata_il IS NULL     AND check_in_il IS NULL))
) ENGINE=InnoDB;

-- ---------------------------------------------------------------------
-- Dati di riferimento (necessari al funzionamento)
-- ---------------------------------------------------------------------

INSERT INTO ruolo (nome) VALUES ('UTENTE'),('OPERATORE'),('BIBLIOTECARIO'),('AMMINISTRATORE');

INSERT INTO spazio (nome, tipo) VALUES
  ('Sala lettura',    'SALA_LETTURA'),
  ('Sala studio',     'SALA_STUDIO'),
  ('Sala per gruppi', 'SALA_GRUPPI');
