-- Initial shared persistence schema for the standalone SQLite application.
-- Applied migrations are immutable; evolve this schema in a later V__ migration.

CREATE TABLE airport (
    airport_code TEXT NOT NULL PRIMARY KEY
        CHECK (length(airport_code) = 3 AND airport_code GLOB '[A-Z][A-Z][A-Z]'),
    display_name TEXT NOT NULL
        CHECK (length(trim(display_name)) BETWEEN 1 AND 120),
    time_zone_id TEXT NOT NULL
        CHECK (length(trim(time_zone_id)) BETWEEN 1 AND 100)
);

CREATE TABLE airline (
    airline_id INTEGER PRIMARY KEY CHECK (airline_id > 0),
    airline_code TEXT NOT NULL UNIQUE
        CHECK (length(airline_code) BETWEEN 2 AND 3 AND airline_code GLOB '[A-Z]*'
            AND airline_code NOT GLOB '*[^A-Z0-9]*'),
    name TEXT NOT NULL CHECK (length(trim(name)) BETWEEN 1 AND 120),
    active INTEGER NOT NULL DEFAULT 1
        CHECK (typeof(active) = 'integer' AND active IN (0, 1)),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0)
);

CREATE TABLE route (
    route_id INTEGER PRIMARY KEY CHECK (route_id > 0),
    origin_airport_code TEXT NOT NULL,
    destination_airport_code TEXT NOT NULL,
    distance_m INTEGER
        CHECK (distance_m IS NULL OR (typeof(distance_m) = 'integer' AND distance_m > 0)),
    route_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (route_status IN ('ACTIVE', 'RETIRED')),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT uq_route_origin_destination UNIQUE (origin_airport_code, destination_airport_code),
    CONSTRAINT ck_route_distinct_airports CHECK (origin_airport_code <> destination_airport_code),
    CONSTRAINT fk_route_origin_airport FOREIGN KEY (origin_airport_code)
        REFERENCES airport (airport_code) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_route_destination_airport FOREIGN KEY (destination_airport_code)
        REFERENCES airport (airport_code) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_route_destination_airport ON route (destination_airport_code);

CREATE TABLE aircraft (
    aircraft_id INTEGER PRIMARY KEY CHECK (aircraft_id > 0),
    model TEXT NOT NULL CHECK (length(trim(model)) BETWEEN 1 AND 120),
    capacity INTEGER NOT NULL
        CHECK (typeof(capacity) = 'integer' AND capacity > 0),
    aircraft_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (aircraft_status IN ('ACTIVE', 'RETIRED')),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0)
);

CREATE TABLE flight (
    flight_id INTEGER PRIMARY KEY CHECK (flight_id > 0),
    flight_number TEXT NOT NULL
        CHECK (length(trim(flight_number)) BETWEEN 1 AND 16
            AND flight_number = upper(flight_number)
            AND flight_number NOT GLOB '*[^A-Z0-9]*'),
    airline_id INTEGER NOT NULL,
    route_id INTEGER NOT NULL,
    aircraft_id INTEGER NOT NULL,
    seat_capacity INTEGER NOT NULL
        CHECK (typeof(seat_capacity) = 'integer' AND seat_capacity > 0),
    departure_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(departure_at_utc) = 24
            AND departure_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    arrival_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(arrival_at_utc) = 24
            AND arrival_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'
            AND arrival_at_utc > departure_at_utc),
    fare_minor INTEGER NOT NULL
        CHECK (typeof(fare_minor) = 'integer' AND fare_minor >= 0),
    fare_currency TEXT NOT NULL
        CHECK (length(fare_currency) = 3 AND fare_currency GLOB '[A-Z][A-Z][A-Z]'),
    flight_status TEXT NOT NULL DEFAULT 'SCHEDULED'
        CHECK (flight_status IN ('SCHEDULED', 'CANCELLED', 'DEPARTED', 'COMPLETED')),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT uq_flight_carrier_number_departure
        UNIQUE (airline_id, flight_number, departure_at_utc),
    CONSTRAINT fk_flight_airline FOREIGN KEY (airline_id)
        REFERENCES airline (airline_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_flight_route FOREIGN KEY (route_id)
        REFERENCES route (route_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_flight_aircraft FOREIGN KEY (aircraft_id)
        REFERENCES aircraft (aircraft_id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_flight_route_status_departure
    ON flight (route_id, flight_status, departure_at_utc);
CREATE INDEX ix_flight_route_airline_status_departure
    ON flight (route_id, airline_id, flight_status, departure_at_utc);
CREATE INDEX ix_flight_aircraft_status ON flight (aircraft_id, flight_status);

CREATE TABLE user_account (
    account_id INTEGER PRIMARY KEY CHECK (account_id > 0),
    email_normalized TEXT COLLATE BINARY NOT NULL UNIQUE
        CHECK (length(email_normalized) BETWEEN 3 AND 254
            AND email_normalized = trim(email_normalized)
            AND instr(email_normalized, '@') > 1),
    password_verifier TEXT NOT NULL
        CHECK (length(password_verifier) BETWEEN 1 AND 1024),
    role TEXT NOT NULL
        CHECK (role IN ('CUSTOMER', 'FLIGHT_AGENT', 'SYSTEM_ADMINISTRATOR')),
    account_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (account_status IN ('ACTIVE', 'DISABLED')),
    created_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(created_at_utc) = 24
            AND created_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0)
);

CREATE TABLE customer_profile (
    customer_id INTEGER PRIMARY KEY CHECK (customer_id > 0),
    account_id INTEGER UNIQUE,
    first_name TEXT NOT NULL CHECK (length(trim(first_name)) BETWEEN 1 AND 100),
    last_name TEXT NOT NULL CHECK (length(trim(last_name)) BETWEEN 1 AND 100),
    contact_email TEXT
        CHECK (contact_email IS NULL OR length(trim(contact_email)) BETWEEN 1 AND 254),
    phone TEXT CHECK (phone IS NULL OR length(trim(phone)) BETWEEN 1 AND 40),
    profile_status TEXT NOT NULL DEFAULT 'ACTIVE'
        CHECK (profile_status IN ('ACTIVE', 'ARCHIVED')),
    created_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(created_at_utc) = 24
            AND created_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT fk_customer_profile_account FOREIGN KEY (account_id)
        REFERENCES user_account (account_id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE TABLE reservation (
    reservation_id INTEGER PRIMARY KEY CHECK (reservation_id > 0),
    customer_id INTEGER NOT NULL,
    flight_id INTEGER NOT NULL,
    confirmation_code TEXT NOT NULL UNIQUE
        CHECK (length(trim(confirmation_code)) BETWEEN 1 AND 64),
    booking_request_key TEXT NOT NULL UNIQUE
        CHECK (length(trim(booking_request_key)) BETWEEN 1 AND 64),
    status TEXT NOT NULL DEFAULT 'PENDING_PAYMENT'
        CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED')),
    passenger_count INTEGER NOT NULL
        CHECK (typeof(passenger_count) = 'integer' AND passenger_count > 0),
    total_minor INTEGER NOT NULL
        CHECK (typeof(total_minor) = 'integer' AND total_minor >= 0),
    currency TEXT NOT NULL
        CHECK (length(currency) = 3 AND currency GLOB '[A-Z][A-Z][A-Z]'),
    booked_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(booked_at_utc) = 24
            AND booked_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    cancelled_at_utc TEXT COLLATE BINARY
        CHECK (cancelled_at_utc IS NULL OR
            (length(cancelled_at_utc) = 24
            AND cancelled_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'
            AND cancelled_at_utc >= booked_at_utc)),
    current_revision_no INTEGER NOT NULL DEFAULT 1
        CHECK (typeof(current_revision_no) = 'integer' AND current_revision_no > 0),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT ck_reservation_cancel_timestamp CHECK (
        (status = 'CANCELLED' AND cancelled_at_utc IS NOT NULL)
        OR (status <> 'CANCELLED' AND cancelled_at_utc IS NULL)
    ),
    CONSTRAINT fk_reservation_customer FOREIGN KEY (customer_id)
        REFERENCES customer_profile (customer_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_reservation_flight FOREIGN KEY (flight_id)
        REFERENCES flight (flight_id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_reservation_customer_booked ON reservation (customer_id, booked_at_utc);
CREATE INDEX ix_reservation_flight_status ON reservation (flight_id, status);

CREATE TABLE reservation_revision (
    reservation_id INTEGER NOT NULL,
    revision_no INTEGER NOT NULL
        CHECK (typeof(revision_no) = 'integer' AND revision_no > 0),
    flight_id INTEGER NOT NULL,
    changed_by_account_id INTEGER,
    action TEXT NOT NULL CHECK (action IN ('CREATED', 'MODIFIED', 'CONFIRMED', 'CANCELLED')),
    status TEXT NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'CONFIRMED', 'CANCELLED')),
    passenger_count INTEGER NOT NULL
        CHECK (typeof(passenger_count) = 'integer' AND passenger_count > 0),
    total_minor INTEGER NOT NULL
        CHECK (typeof(total_minor) = 'integer' AND total_minor >= 0),
    currency TEXT NOT NULL
        CHECK (length(currency) = 3 AND currency GLOB '[A-Z][A-Z][A-Z]'),
    airline_code_snapshot TEXT NOT NULL
        CHECK (length(trim(airline_code_snapshot)) BETWEEN 2 AND 3),
    flight_number_snapshot TEXT NOT NULL
        CHECK (length(trim(flight_number_snapshot)) BETWEEN 1 AND 16),
    origin_airport_code_snapshot TEXT NOT NULL
        CHECK (length(origin_airport_code_snapshot) = 3),
    destination_airport_code_snapshot TEXT NOT NULL
        CHECK (length(destination_airport_code_snapshot) = 3),
    origin_time_zone_id_snapshot TEXT NOT NULL
        CHECK (length(trim(origin_time_zone_id_snapshot)) BETWEEN 1 AND 100),
    destination_time_zone_id_snapshot TEXT NOT NULL
        CHECK (length(trim(destination_time_zone_id_snapshot)) BETWEEN 1 AND 100),
    departure_at_utc_snapshot TEXT COLLATE BINARY NOT NULL
        CHECK (length(departure_at_utc_snapshot) = 24
            AND departure_at_utc_snapshot GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    arrival_at_utc_snapshot TEXT COLLATE BINARY NOT NULL
        CHECK (length(arrival_at_utc_snapshot) = 24
            AND arrival_at_utc_snapshot GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'
            AND arrival_at_utc_snapshot > departure_at_utc_snapshot),
    changed_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(changed_at_utc) = 24
            AND changed_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    PRIMARY KEY (reservation_id, revision_no),
    CONSTRAINT fk_revision_reservation FOREIGN KEY (reservation_id)
        REFERENCES reservation (reservation_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_revision_flight FOREIGN KEY (flight_id)
        REFERENCES flight (flight_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_revision_actor FOREIGN KEY (changed_by_account_id)
        REFERENCES user_account (account_id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_reservation_revision_flight ON reservation_revision (flight_id);
CREATE INDEX ix_reservation_revision_actor ON reservation_revision (changed_by_account_id);

CREATE TABLE payment_record (
    payment_id INTEGER PRIMARY KEY CHECK (payment_id > 0),
    reservation_id INTEGER NOT NULL,
    priced_revision_no INTEGER NOT NULL
        CHECK (typeof(priced_revision_no) = 'integer' AND priced_revision_no > 0),
    attempt_key TEXT NOT NULL UNIQUE CHECK (length(trim(attempt_key)) BETWEEN 1 AND 64),
    amount_minor INTEGER NOT NULL
        CHECK (typeof(amount_minor) = 'integer' AND amount_minor >= 0),
    currency TEXT NOT NULL
        CHECK (length(currency) = 3 AND currency GLOB '[A-Z][A-Z][A-Z]'),
    method TEXT NOT NULL CHECK (length(trim(method)) BETWEEN 1 AND 32),
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED')),
    attempted_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(attempted_at_utc) = 24
            AND attempted_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    completed_at_utc TEXT COLLATE BINARY
        CHECK (completed_at_utc IS NULL OR
            (length(completed_at_utc) = 24
            AND completed_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'
            AND completed_at_utc >= attempted_at_utc)),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT ck_payment_completion_timestamp CHECK (
        (status = 'PENDING' AND completed_at_utc IS NULL)
        OR (status IN ('SUCCEEDED', 'FAILED') AND completed_at_utc IS NOT NULL)
    ),
    CONSTRAINT fk_payment_priced_revision FOREIGN KEY (reservation_id, priced_revision_no)
        REFERENCES reservation_revision (reservation_id, revision_no)
        ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_payment_priced_revision
    ON payment_record (reservation_id, priced_revision_no);
CREATE UNIQUE INDEX uq_payment_one_success_per_reservation
    ON payment_record (reservation_id) WHERE status = 'SUCCEEDED';

CREATE TABLE promotion (
    promotion_id INTEGER PRIMARY KEY CHECK (promotion_id > 0),
    title TEXT NOT NULL CHECK (length(trim(title)) BETWEEN 1 AND 200),
    message TEXT NOT NULL CHECK (length(trim(message)) BETWEEN 1 AND 4000),
    active_from TEXT CHECK (active_from IS NULL OR
        (length(active_from) = 10 AND active_from GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]')),
    active_until TEXT CHECK (active_until IS NULL OR
        (length(active_until) = 10 AND active_until GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]')),
    active INTEGER NOT NULL DEFAULT 1
        CHECK (typeof(active) = 'integer' AND active IN (0, 1)),
    version INTEGER NOT NULL DEFAULT 0
        CHECK (typeof(version) = 'integer' AND version >= 0),
    CONSTRAINT ck_promotion_active_dates CHECK (
        active_from IS NULL OR active_until IS NULL OR active_until >= active_from
    )
);

CREATE TABLE monthly_promotion_selection (
    month_start TEXT COLLATE BINARY NOT NULL PRIMARY KEY
        CHECK (length(month_start) = 10
            AND month_start GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-01'),
    promotion_id INTEGER NOT NULL,
    selected_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(selected_at_utc) = 24
            AND selected_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    CONSTRAINT fk_monthly_selection_promotion FOREIGN KEY (promotion_id)
        REFERENCES promotion (promotion_id) ON UPDATE RESTRICT ON DELETE RESTRICT
);

CREATE INDEX ix_monthly_selection_promotion ON monthly_promotion_selection (promotion_id);

CREATE TABLE promotion_display_receipt (
    month_start TEXT COLLATE BINARY NOT NULL PRIMARY KEY,
    acknowledged_at_utc TEXT COLLATE BINARY NOT NULL
        CHECK (length(acknowledged_at_utc) = 24
            AND acknowledged_at_utc GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]T[0-9][0-9]:[0-9][0-9]:[0-9][0-9].[0-9][0-9][0-9]Z'),
    CONSTRAINT fk_display_receipt_selection FOREIGN KEY (month_start)
        REFERENCES monthly_promotion_selection (month_start) ON UPDATE RESTRICT ON DELETE RESTRICT
);
