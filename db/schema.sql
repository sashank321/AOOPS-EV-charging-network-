BEGIN;

CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE IF NOT EXISTS stations (
    id text PRIMARY KEY,
    name text NOT NULL CHECK (btrim(name) <> '')
);

CREATE TABLE IF NOT EXISTS chargers (
    id text PRIMARY KEY,
    station_id text NOT NULL REFERENCES stations(id),
    charger_type text NOT NULL CHECK (charger_type IN ('AC', 'DC_FAST')),
    online boolean NOT NULL DEFAULT true
);

CREATE TABLE IF NOT EXISTS reservations (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    charger_id text NOT NULL REFERENCES chargers(id),
    driver_id text NOT NULL CHECK (btrim(driver_id) <> ''),
    starts_at timestamptz NOT NULL,
    ends_at timestamptz NOT NULL,
    cancelled_at timestamptz,
    CHECK (ends_at > starts_at),
    UNIQUE (id, charger_id),
    CONSTRAINT reservations_no_overlap EXCLUDE USING gist (
        charger_id WITH =,
        (tstzrange(starts_at, ends_at, '[)')) WITH &&
    ) WHERE (cancelled_at IS NULL)
);

CREATE TABLE IF NOT EXISTS charging_sessions (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reservation_id bigint NOT NULL UNIQUE,
    charger_id text NOT NULL,
    started_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    finished_at timestamptz,
    energy_wh bigint NOT NULL DEFAULT 0 CHECK (energy_wh >= 0),
    CHECK (finished_at IS NULL OR finished_at >= started_at),
    FOREIGN KEY (reservation_id, charger_id) REFERENCES reservations(id, charger_id)
);

CREATE UNIQUE INDEX IF NOT EXISTS one_active_session_per_charger
    ON charging_sessions (charger_id) WHERE finished_at IS NULL;

CREATE TABLE IF NOT EXISTS charging_receipts (
    session_id bigint PRIMARY KEY REFERENCES charging_sessions(id),
    amount_paise bigint NOT NULL CHECK (amount_paise >= 0)
);

ALTER TABLE chargers
    ADD COLUMN IF NOT EXISTS effective_power_w integer CHECK (effective_power_w > 0),
    ADD COLUMN IF NOT EXISTS rate_paise_per_kwh bigint CHECK (rate_paise_per_kwh >= 0);

ALTER TABLE reservations
    ADD COLUMN IF NOT EXISTS target_wh bigint CHECK (target_wh > 0),
    ADD COLUMN IF NOT EXISTS departure_at timestamptz,
    ADD COLUMN IF NOT EXISTS booked_rate_paise bigint CHECK (booked_rate_paise >= 0);

ALTER TABLE charging_sessions
    ADD COLUMN IF NOT EXISTS interrupted boolean NOT NULL DEFAULT false;

CREATE TABLE IF NOT EXISTS recovery_cases (
    source_session_id bigint PRIMARY KEY REFERENCES charging_sessions(id),
    remaining_wh bigint NOT NULL CHECK (remaining_wh > 0),
    backup_reservation_id bigint UNIQUE REFERENCES reservations(id),
    opened_at timestamptz NOT NULL DEFAULT clock_timestamp()
);

COMMIT;
