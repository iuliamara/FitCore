-- Only NEW profile databases may receive this migration. Never baseline historical files.
CREATE TABLE fitcore_database_metadata (
 id INTEGER PRIMARY KEY CHECK (id = 1),
 environment VARCHAR(16) NOT NULL CHECK (environment IN ('dev', 'demo', 'test')),
 initialized_at TEXT NOT NULL DEFAULT (strftime('%Y-%m-%dT%H:%M:%fZ', 'now'))
);
INSERT INTO fitcore_database_metadata (id, environment) VALUES (1, '${fitcore_environment}');

CREATE TABLE users (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 nume VARCHAR(255) NOT NULL CHECK (length(trim(nume)) > 0),
 email VARCHAR(255) NOT NULL COLLATE NOCASE UNIQUE CHECK (length(trim(email)) > 0),
 parola VARCHAR(255) NOT NULL CHECK (length(parola) > 0),
 rol VARCHAR(255) NOT NULL CHECK (rol IN ('CLIENT', 'ANTRENOR', 'ADMIN'))
);
CREATE TABLE clients (
 id INTEGER NOT NULL PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 greutate FLOAT CHECK (greutate IS NULL OR greutate >= 0),
 inaltime FLOAT CHECK (inaltime IS NULL OR inaltime >= 0),
 obiectiv VARCHAR(255)
);
CREATE TABLE antrenori (
 id INTEGER NOT NULL PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 specializare VARCHAR(255)
);
CREATE TABLE staff (
 id INTEGER NOT NULL PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
 nivel_acces VARCHAR(255)
);
CREATE TABLE tipuri_abonament (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 denumire VARCHAR(255) NOT NULL CHECK (length(trim(denumire)) > 0),
 pret FLOAT NOT NULL CHECK (pret >= 0),
 durata_zile INTEGER NOT NULL CHECK (typeof(durata_zile) = 'integer' AND durata_zile > 0),
 beneficii VARCHAR(255),
 este_activ INTEGER NOT NULL DEFAULT 1 CHECK (este_activ IN (0, 1))
);
CREATE TABLE abonamente_clienti (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 client_id INTEGER NOT NULL REFERENCES clients(id),
 tip_id INTEGER NOT NULL REFERENCES tipuri_abonament(id),
 data_activare DATE NOT NULL,
 data_expirare DATE NOT NULL,
 este_activ INTEGER NOT NULL CHECK (este_activ IN (0, 1)),
 CHECK (data_expirare > data_activare)
);
CREATE TABLE clase_grup (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 trainer_id INTEGER NOT NULL REFERENCES antrenori(id),
 tip VARCHAR(255) NOT NULL CHECK (length(trim(tip)) > 0),
 data_ora TIMESTAMP NOT NULL,
 capacitate_maxima INTEGER NOT NULL CHECK (typeof(capacitate_maxima) = 'integer' AND capacitate_maxima > 0),
 locuri_disponibile INTEGER NOT NULL CHECK (
  typeof(locuri_disponibile) = 'integer' AND locuri_disponibile >= 0 AND locuri_disponibile <= capacitate_maxima)
);
CREATE TABLE rezervari (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 client_id INTEGER NOT NULL REFERENCES clients(id),
 clasa_id INTEGER NOT NULL REFERENCES clase_grup(id),
 status VARCHAR(255) NOT NULL CHECK (status IN ('activ', 'arhivat'))
);
CREATE TABLE colaborari (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 client_id INTEGER NOT NULL REFERENCES clients(id),
 trainer_id INTEGER NOT NULL REFERENCES antrenori(id),
 status VARCHAR(255) NOT NULL CHECK (status IN ('pending', 'accepted', 'rejected')),
 created_at TIMESTAMP NOT NULL
);
CREATE TABLE plan_antrenament (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 client_id INTEGER NOT NULL REFERENCES clients(id),
 antrenor_id INTEGER NOT NULL REFERENCES antrenori(id),
 data_creare DATE NOT NULL,
 status VARCHAR(255) NOT NULL CHECK (status IN ('Activ', 'Inactiv', 'Arhivat')),
 tip_plan VARCHAR(255) NOT NULL CHECK (length(trim(tip_plan)) > 0)
);
CREATE TABLE exercitiu (
 id INTEGER PRIMARY KEY AUTOINCREMENT,
 plan_id INTEGER NOT NULL REFERENCES plan_antrenament(id) ON DELETE CASCADE,
 nume VARCHAR(255) NOT NULL CHECK (length(trim(nume)) > 0),
 serii INTEGER NOT NULL CHECK (typeof(serii) = 'integer' AND serii > 0),
 repetari INTEGER NOT NULL CHECK (typeof(repetari) = 'integer' AND repetari > 0)
);
CREATE TABLE demo_seed_history (
 version INTEGER PRIMARY KEY CHECK (version > 0),
 reference_date DATE NOT NULL,
 days INTEGER NOT NULL CHECK (days > 0),
 created_at TIMESTAMP NOT NULL
);

CREATE INDEX idx_users_role ON users(rol);
CREATE INDEX idx_membership_client_active_date ON abonamente_clienti(client_id, este_activ, data_activare DESC);
CREATE INDEX idx_membership_offer ON abonamente_clienti(tip_id);
CREATE INDEX idx_classes_date ON clase_grup(data_ora);
CREATE INDEX idx_classes_trainer_date ON clase_grup(trainer_id, data_ora);
CREATE INDEX idx_reservations_client ON rezervari(client_id);
CREATE INDEX idx_reservations_class ON rezervari(clasa_id);
CREATE INDEX idx_coaching_trainer_status ON colaborari(trainer_id, status);
CREATE INDEX idx_coaching_client_status_date ON colaborari(client_id, status, created_at DESC);
CREATE INDEX idx_plans_trainer ON plan_antrenament(antrenor_id);
CREATE INDEX idx_plans_client_status_date ON plan_antrenament(client_id, status, data_creare DESC);
CREATE INDEX idx_exercises_plan ON exercitiu(plan_id);

-- JOINED persistence inserts users BEFORE its subtype. Do not require the child
-- during parent INSERT; require every child to reference the correct parent role.
CREATE TRIGGER clients_role_insert BEFORE INSERT ON clients
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'CLIENT')
BEGIN SELECT RAISE(ABORT, 'Client subtype requires CLIENT role'); END;
CREATE TRIGGER clients_role_update BEFORE UPDATE OF id ON clients
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'CLIENT')
BEGIN SELECT RAISE(ABORT, 'Client subtype requires CLIENT role'); END;
CREATE TRIGGER antrenori_role_insert BEFORE INSERT ON antrenori
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'ANTRENOR')
BEGIN SELECT RAISE(ABORT, 'Trainer subtype requires ANTRENOR role'); END;
CREATE TRIGGER antrenori_role_update BEFORE UPDATE OF id ON antrenori
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'ANTRENOR')
BEGIN SELECT RAISE(ABORT, 'Trainer subtype requires ANTRENOR role'); END;
CREATE TRIGGER staff_role_insert BEFORE INSERT ON staff
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'ADMIN')
BEGIN SELECT RAISE(ABORT, 'Staff subtype requires ADMIN role'); END;
CREATE TRIGGER staff_role_update BEFORE UPDATE OF id ON staff
WHEN EXISTS (SELECT 1 FROM users WHERE id = NEW.id AND rol <> 'ADMIN')
BEGIN SELECT RAISE(ABORT, 'Staff subtype requires ADMIN role'); END;
CREATE TRIGGER users_role_update BEFORE UPDATE OF rol ON users
WHEN (NEW.rol <> 'CLIENT' AND EXISTS (SELECT 1 FROM clients WHERE id = OLD.id))
 OR (NEW.rol <> 'ANTRENOR' AND EXISTS (SELECT 1 FROM antrenori WHERE id = OLD.id))
 OR (NEW.rol <> 'ADMIN' AND EXISTS (SELECT 1 FROM staff WHERE id = OLD.id))
BEGIN SELECT RAISE(ABORT, 'Role conflicts with an existing subtype'); END;
