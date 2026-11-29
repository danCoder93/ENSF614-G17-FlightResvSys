-- Validate legacy rows with migration-local SQL guards. Invalid data aborts V3 transactionally.
CREATE TEMP TABLE v3_invalid_email_character (
    character TEXT PRIMARY KEY
);

WITH RECURSIVE c0_control(codepoint) AS (
    SELECT 1
    UNION ALL
    SELECT codepoint + 1 FROM c0_control WHERE codepoint < 31
), c1_control(codepoint) AS (
    SELECT 127
    UNION ALL
    SELECT codepoint + 1 FROM c1_control WHERE codepoint < 159
)
INSERT INTO v3_invalid_email_character(character)
SELECT char(codepoint) FROM c0_control
UNION ALL SELECT char(codepoint) FROM c1_control
UNION ALL SELECT char(5760)
UNION ALL SELECT char(32)
UNION ALL SELECT char(8192)
UNION ALL SELECT char(8193)
UNION ALL SELECT char(8194)
UNION ALL SELECT char(8195)
UNION ALL SELECT char(8196)
UNION ALL SELECT char(8197)
UNION ALL SELECT char(8198)
UNION ALL SELECT char(8199)
UNION ALL SELECT char(8200)
UNION ALL SELECT char(8201)
UNION ALL SELECT char(8202)
UNION ALL SELECT char(8232)
UNION ALL SELECT char(8233)
UNION ALL SELECT char(8287)
UNION ALL SELECT char(12288);

-- Reject ASCII punctuation forbidden in DNS domain labels while allowing Unicode letters/digits.
CREATE TEMP TABLE v3_invalid_domain_character (
    character TEXT PRIMARY KEY
);

INSERT INTO v3_invalid_domain_character(character)
VALUES ('!'), ('"'), ('#'), ('$'), ('%'), ('&'), (''''), ('('), (')'), ('*'), ('+'), (','),
       ('/'), (':'), (';'), ('<'), ('='), ('>'), ('?'), ('@'), ('['), (']'), ('^'),
       ('_'), ('`'), ('{'), ('|'), ('}'), ('~');

INSERT INTO v3_invalid_domain_character(character) VALUES (char(92));

CREATE TEMP TABLE v3_migration_assertion (
    check_name TEXT NOT NULL,
    failure_count INTEGER NOT NULL
);

CREATE TEMP TRIGGER v3_migration_assertion_guard
BEFORE INSERT ON v3_migration_assertion
WHEN NEW.failure_count > 0
BEGIN
    SELECT CASE NEW.check_name
        WHEN 'account_email' THEN RAISE(ABORT, 'V3 found invalid normalized account email data')
        WHEN 'unlinked_profile' THEN RAISE(ABORT, 'V3 found unlinked customer profiles requiring reconciliation')
        WHEN 'missing_profile' THEN RAISE(ABORT, 'V3 found accounts without customer profiles requiring reconciliation')
        WHEN 'contact_email' THEN RAISE(ABORT, 'V3 found invalid customer contact email data')
        WHEN 'foreign_key' THEN RAISE(ABORT, 'V3 foreign-key integrity check failed')
        ELSE RAISE(ABORT, 'V3 migration precondition failed')
    END;
END;

WITH account_email AS (
    SELECT email_normalized AS email,
           instr(email_normalized, '@') AS at_position,
           substr(email_normalized, instr(email_normalized, '@') + 1) AS domain
    FROM user_account
)
INSERT INTO v3_migration_assertion
SELECT 'account_email', count(*)
FROM account_email
WHERE email IS NULL
   OR length(email) NOT BETWEEN 3 AND 254
   OR email <> trim(email)
   OR email <> lower(email)
   OR instr(email, char(0)) > 0
   OR EXISTS (
       SELECT 1 FROM v3_invalid_email_character invalid
       WHERE instr(email, invalid.character) > 0
   )
   OR at_position <= 1
   OR length(email) - length(replace(email, '@', '')) <> 1
   OR EXISTS (
       SELECT 1 FROM v3_invalid_domain_character invalid
       WHERE instr(domain, invalid.character) > 0
   )
   OR domain NOT LIKE '%.%'
   OR domain LIKE '.%' OR domain LIKE '%.' OR domain LIKE '%..%'
   OR domain LIKE '-%' OR domain LIKE '%-' OR domain LIKE '%.-%' OR domain LIKE '%-.%';

-- Replace generic demo logins for the original five accounts while preserving IDs and credentials.
CREATE TEMP TABLE v3_seed_identity_rename (
    old_email TEXT PRIMARY KEY,
    new_email TEXT NOT NULL UNIQUE,
    first_name TEXT NOT NULL,
    last_name TEXT NOT NULL
);

INSERT INTO v3_seed_identity_rename(old_email, new_email, first_name, last_name)
VALUES
    ('demo.customer01@flight-resv.test', 'avery.morgan@flight-resv.test', 'Avery', 'Morgan'),
    ('demo.customer02@flight-resv.test', 'sam.rivera@flight-resv.test', 'Sam', 'Rivera'),
    ('demo.customer03@flight-resv.test', 'jordan.kim@flight-resv.test', 'Jordan', 'Kim'),
    ('demo.agent@flight-resv.test', 'taylor.brooks@flight-resv.test', 'Taylor', 'Brooks'),
    ('demo.admin@flight-resv.test', 'alex.chen@flight-resv.test', 'Alex', 'Chen');

UPDATE customer_profile
SET contact_email = (
    SELECT rename.new_email
    FROM v3_seed_identity_rename rename
    WHERE rename.old_email = customer_profile.contact_email
)
WHERE EXISTS (
    SELECT 1
    FROM v3_seed_identity_rename rename
    WHERE rename.old_email = customer_profile.contact_email
);

UPDATE user_account
SET email_normalized = (
    SELECT rename.new_email
    FROM v3_seed_identity_rename rename
    WHERE rename.old_email = user_account.email_normalized
)
WHERE EXISTS (
    SELECT 1
    FROM v3_seed_identity_rename rename
    WHERE rename.old_email = user_account.email_normalized
);

INSERT INTO v3_migration_assertion
SELECT 'unlinked_profile', count(*)
FROM customer_profile profile
WHERE profile.account_id IS NULL
   OR NOT EXISTS (
       SELECT 1 FROM user_account account WHERE account.account_id = profile.account_id
   );

-- Repair only missing contact addresses whose linked login account is unambiguous.
UPDATE customer_profile
SET contact_email = (
    SELECT account.email_normalized
    FROM user_account account
    WHERE account.account_id = customer_profile.account_id
)
WHERE contact_email IS NULL OR length(trim(contact_email)) = 0;

-- V2's two known staff accounts also require their customer identity rows.
INSERT INTO customer_profile(account_id, first_name, last_name, contact_email, created_at_utc)
SELECT account.account_id, identity.first_name, identity.last_name,
       account.email_normalized,
       account.created_at_utc
FROM user_account account
JOIN v3_seed_identity_rename identity ON identity.new_email = account.email_normalized
WHERE account.role IN ('FLIGHT_AGENT', 'SYSTEM_ADMINISTRATOR')
  AND NOT EXISTS (
      SELECT 1 FROM customer_profile profile WHERE profile.account_id = account.account_id
  );

-- Five additional classroom personas: three customers, one flight agent, and one administrator.
INSERT INTO user_account(email_normalized, password_verifier, role, created_at_utc)
VALUES
    ('maya.patel@flight-resv.test', 'pbkdf2-sha256$600000$i4FwiPFbIuNSLFmwssqvUw$NaK38EMPewDrK-wpqc8B_Uxv37-tgR41fGTbzd3oZVM', 'CUSTOMER', '2026-11-28T10:05:00.000Z'),
    ('luca.moretti@flight-resv.test', 'pbkdf2-sha256$600000$b6HqW8Wq5IMwX1sw_Ry4UA$u7KYEmYvaVAQRL8DJr48N8M_ZDuqVjeez7jqGF1Rfis', 'CUSTOMER', '2026-11-28T10:06:00.000Z'),
    ('nia.okafor@flight-resv.test', 'pbkdf2-sha256$600000$RDB7f_E1TSWZMiYjCBwrEQ$jXX2MMljtq_Ec0qIaRoFqXccgWn-WA91-mCHzPBLI4s', 'CUSTOMER', '2026-11-28T10:07:00.000Z'),
    ('sofia.chen@flight-resv.test', 'pbkdf2-sha256$600000$2VbjHFuJpJ5lbzrMziYaJw$_mZl2XbcEaHVynTjL-WGL6LnbW1ziVv3CRvdkKjnYW8', 'FLIGHT_AGENT', '2026-11-28T10:08:00.000Z'),
    ('daniel.ibrahim@flight-resv.test', 'pbkdf2-sha256$600000$r0cxObzWF752f1xLyXI8rA$k8nTpRKVM6dqizxWHrvCp2iVmOLONrLrQqKVDkoDKKk', 'SYSTEM_ADMINISTRATOR', '2026-11-28T10:09:00.000Z')
ON CONFLICT (email_normalized) DO NOTHING;

WITH profile_seed(email, first_name, last_name) AS (VALUES
    ('maya.patel@flight-resv.test', 'Maya', 'Patel'),
    ('luca.moretti@flight-resv.test', 'Luca', 'Moretti'),
    ('nia.okafor@flight-resv.test', 'Nia', 'Okafor'),
    ('sofia.chen@flight-resv.test', 'Sofia', 'Chen'),
    ('daniel.ibrahim@flight-resv.test', 'Daniel', 'Ibrahim')
)
INSERT INTO customer_profile(account_id, first_name, last_name, contact_email, created_at_utc)
SELECT account.account_id, seed.first_name, seed.last_name,
       account.email_normalized, account.created_at_utc
FROM profile_seed seed
JOIN user_account account ON account.email_normalized = seed.email
WHERE NOT EXISTS (
    SELECT 1 FROM customer_profile profile WHERE profile.account_id = account.account_id
)
ON CONFLICT (account_id) DO NOTHING;

INSERT INTO v3_migration_assertion
SELECT 'missing_profile', count(*)
FROM user_account account
WHERE NOT EXISTS (
    SELECT 1 FROM customer_profile profile WHERE profile.account_id = account.account_id
);

WITH profile_email AS (
    SELECT contact_email AS email,
           instr(contact_email, '@') AS at_position,
           substr(contact_email, instr(contact_email, '@') + 1) AS domain
    FROM customer_profile
)
INSERT INTO v3_migration_assertion
SELECT 'contact_email', count(*)
FROM profile_email
WHERE email IS NULL
   OR length(email) NOT BETWEEN 3 AND 254
   OR email <> trim(email)
   OR instr(email, char(0)) > 0
   OR EXISTS (
       SELECT 1 FROM v3_invalid_email_character invalid
       WHERE instr(email, invalid.character) > 0
   )
   OR at_position <= 1
   OR length(email) - length(replace(email, '@', '')) <> 1
   OR EXISTS (
       SELECT 1 FROM v3_invalid_domain_character invalid
       WHERE instr(domain, invalid.character) > 0
   )
   OR domain NOT LIKE '%.%'
   OR domain LIKE '.%' OR domain LIKE '%.' OR domain LIKE '%..%'
   OR domain LIKE '-%' OR domain LIKE '%-' OR domain LIKE '%.-%' OR domain LIKE '%-.%';

CREATE TABLE staff_profile (
    account_id INTEGER PRIMARY KEY CHECK(account_id > 0)
        REFERENCES user_account(account_id) ON UPDATE RESTRICT ON DELETE RESTRICT,
    employee_number TEXT NOT NULL UNIQUE
        CHECK(length(employee_number) BETWEEN 1 AND 64)
);

CREATE TRIGGER trg_customer_profile_required_insert
BEFORE INSERT ON customer_profile
WHEN NEW.account_id IS NULL OR NEW.contact_email IS NULL
  OR length(trim(NEW.contact_email)) = 0
BEGIN
    SELECT RAISE(ABORT, 'customer profile requires account and contact email');
END;

CREATE TRIGGER trg_customer_profile_required_update
BEFORE UPDATE OF account_id, contact_email ON customer_profile
WHEN NEW.account_id IS NULL OR NEW.contact_email IS NULL
  OR length(trim(NEW.contact_email)) = 0
BEGIN
    SELECT RAISE(ABORT, 'customer profile requires account and contact email');
END;

INSERT INTO staff_profile(account_id, employee_number)
SELECT account_id, 'EMP-' || printf('%06d', account_id)
FROM user_account
WHERE role IN ('FLIGHT_AGENT', 'SYSTEM_ADMINISTRATOR')
ORDER BY account_id;

INSERT INTO v3_migration_assertion
SELECT 'foreign_key', count(*) FROM pragma_foreign_key_check;

DROP TABLE v3_migration_assertion;
DROP TABLE v3_invalid_email_character;
DROP TABLE v3_invalid_domain_character;
DROP TABLE v3_seed_identity_rename;
