# Package A account, login, and customer management

Package A provides account registration, login/logout, customer-profile management, staff identity, administrator role promotion, and the shared role-aware application window. It does not implement flight search, reservation, payment, or flight-management workflows; Packages B–D consume the account and authorization contracts.

## Start the application and sign in

From the repository root, run `./gradlew run` with JDK 21 and a graphical desktop. Startup applies Flyway migrations before opening the login screen. The default database is `~/.flight-resv/flight-reservation.db`; set `FLIGHT_RESV_DB_PATH` to use another SQLite file. Existing V2 databases upgrade automatically through V3. Do not delete or reset a populated database to install this feature.

The V2 baseline provides the classroom accounts below. Their credentials are fixtures for course evaluation, not deployment credentials.

| Persona | Login email | Password |
| --- | --- | --- |
| Customer | `demo.customer01@flight-resv.test` | `Demo-Customer-01-2026!` |
| Customer | `demo.customer02@flight-resv.test` | `Demo-Customer-02-2026!` |
| Customer | `demo.customer03@flight-resv.test` | `Demo-Customer-03-2026!` |
| Flight Agent | `demo.agent@flight-resv.test` | `Demo-Agent-2026!` |
| System Administrator | `demo.admin@flight-resv.test` | `Demo-Admin-2026!` |

See the [baseline dataset guide](./global-baseline-dataset.md) for seeded flights and reservation examples. New accounts use a minimum 15-code-point and maximum 128-code-point password; existing supported seeded verifiers remain valid without resets.

## Account, profile, and session model

An account owns its normalized login email, password verifier, one current role, account status, creation time, and optimistic version. Every account has one required customer profile. Staff-role accounts also have a shared staff profile with a generated employee number. Each profile refers independently to the same account ID; a customer profile remains attached when an account becomes staff.

```mermaid
erDiagram
    USER_ACCOUNT ||--|| CUSTOMER_PROFILE : "account_id"
    USER_ACCOUNT ||--o| STAFF_PROFILE : "account_id"
    CUSTOMER_PROFILE ||--o{ RESERVATION : "customer_id"

    USER_ACCOUNT {
        INTEGER account_id PK
        TEXT email_normalized UK
        TEXT password_verifier
        TEXT role
        TEXT account_status
        INTEGER version
    }
    CUSTOMER_PROFILE {
        INTEGER customer_id PK
        INTEGER account_id UK_FK
        TEXT first_name
        TEXT last_name
        TEXT contact_email
        TEXT phone
        TEXT profile_status
        INTEGER version
    }
    STAFF_PROFILE {
        INTEGER account_id PK_FK
        TEXT employee_number UK
    }
    RESERVATION {
        INTEGER reservation_id PK
        INTEGER customer_id FK
    }
```

The in-memory authenticated principal contains only account ID and the role read at login. It contains no verifier, password, or persistence entity. Logout, window close, and application exit clear the principal. A role promotion changes authorization after the next login; an already signed-in person keeps the role snapshot from that session. No session table, token, remember-me state, or timeout is introduced.

Passwords use the existing `pbkdf2-sha256$iterations$salt$derivedKey` verifier format with PBKDF2-HMAC-SHA256, 600,000 iterations, a random 16-byte salt, a 32-byte derived key, and unpadded Base64URL encoding. New-password input is validated before encoding. Login verifies the stored supported verifier and does not apply the new-account minimum to existing credentials. Password arrays are copied for worker ownership and cleared when that work finishes; passwords and verifiers are not logged or included in ordinary account read models.

## Roles and permissions

Permissions are a fixed Java mapping. Customer permissions include own-profile access, flight operations supplied by other packages, and create/cancel/view/pay for the customer's own reservations. Flight Agents inherit customer capabilities and may create customer accounts, list/view/edit customer profiles, view customer reservations and schedules, and modify reservations under Package C's rules. System Administrators inherit those capabilities and can list accounts, promote roles, and manage flight data under the owning package's rules.

Every protected application operation checks permission; hiding a tab or button is only a presentation convenience. Customer reservation creation/cancellation checks actual ownership. Staff reservation modification requires the explicit staff permission even when the staff member owns that reservation. A staff profile alone never grants authorization.

Only an administrator can promote an account. Allowed transitions are Customer → Flight Agent, Customer → System Administrator, and Flight Agent → System Administrator. There is no demotion workflow. Promotion does not change customer identity or reservations. The first staff promotion creates one `StaffProfile`; its immutable employee number is `EMP-` followed by the account ID padded with ASCII zeroes to at least six digits. Agent-to-administrator promotion reuses that number.

## Registration and customer details

Self-registration creates an ACTIVE Customer account and required ACTIVE customer profile in one transaction. Contact email initially equals the normalized login email. Staff-assisted registration is an additional entry point using the same fields and always creates a Customer. It requires Flight Agent or Administrator permission and preserves the staff member's session. Neither path changes the role or signs the new account in.

Login email and credentials are not editable through customer management. Owners can edit their own first name, last name, contact email, and optional phone. Agents and administrators can also edit these fields for customer assistance. Contact email must remain valid and nonblank; a blank phone clears it. Updates carry the displayed profile version and reject stale edits rather than overwriting newer data. Roles, account/profile status, staff number, login email, and credentials are outside profile-edit commands.

`CustomerService.customerIdForAccount` is an authorized identity lookup: the owner needs own-profile access and another account's identity requires explicit staff profile-view permission. B/C should resolve customer identity before their own write transaction, or expose the same lookup through that operation's existing repository scope. Do not call an independent transaction from inside another transaction.

## Persistence upgrade and migration boundary

V1 and V2 remain immutable. V3 is an additive Java Flyway migration using Flyway's supplied connection and default transaction. It backfills missing contact email from the linked login email, creates missing customer profiles only for the two known seeded staff accounts that still have a staff role, and creates shared staff rows for staff-role accounts. It preserves IDs, credentials, roles, statuses, versions, valid contact values, reservation history, and existing reservation foreign keys.

V1's `customer_profile.account_id` and `contact_email` columns are physically nullable. V3 avoids rebuilding this table because reservations reference it; insert and update triggers reject null account links and null/blank contact email. The JPA mapping therefore keeps native column nullability truthful while marking the account relationship logically required. Raw SQL tests cover each guarded field. Flyway transaction tests prove late failure rolls back data backfills and records no successful V3 migration.

Migration stops with IDs for reconciliation when it finds an unlinked customer profile, an account without a profile, or incompatible account/contact data. It does not invent an account, role, customer name, or credential. The explicit V3 checksum covers the stable ordered SQL operations and frozen migration policy inputs; it is not an automatic digest of every Java implementation detail. Treat the applied migration as immutable.

## Package integration and remaining UML reconciliation

Package A provides the application-owned account/session and fixed authorization contracts, plus insertion points for the other feature tabs. B/C/D retain their own workflows and authorization checks. This implementation does not add booking changes, seat selection, promotions or payment UI on behalf of those packages.

One product-requirements discrepancy remains for the team to reconcile: PRD US-08 currently lets customers modify their own reservations, while the agreed integration rule gives reservation modification to Flight Agents and Administrators only. Customers still create and cancel their own reservations; staff access does not grant booking or cancellation for another customer. Package C owns the actual reservation-modification fields and must resolve US-08 before its workflow is finalized.

No editable UML source file is present in this repository. When the team's source diagrams are next updated, reconcile them with these behaviors:

- Use-case diagram: add customer self-registration/login, staff-assisted Customer registration, owner profile edit, staff customer-profile assistance, administrator account listing/promotion, and logout. Customers create/cancel only their own bookings. Preserve the term-project actor-to-use-case scope unless the team resolves a conflicting assignment requirement.
- Class diagram: model `UserAccount` linked independently to one required `CustomerProfile` and at most one common `StaffProfile`; roles are an enum with explicit permission mapping, not user subclasses. Preserve `Reservation → CustomerProfile` identity. Include account/profile versions and employee-number immutability.
- Login sequence: begin attempt generation before background work, load credentials/profile state in one short transaction, close the transaction before PBKDF2, then establish account ID/role only if the generation is still current.
- Registration activity/sequence: validate and encode outside the transaction; atomically create Customer account plus profile; route self-registration to Login and assisted registration back to Customers; do not create staff rows during signup.
- State diagram: show unauthenticated → authenticated, logout/exit clearing in-memory state, and role promotion taking effect on the account's next login. Do not add persisted sessions, role switching, or staff-demotion states.
