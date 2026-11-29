# Accounts and access

This feature design explains account registration, login/logout, customer-profile management, staff identity, administrator role promotion, and the shared role-aware application window. It records behavior and integration contracts for other application features. See the [monthly promotions design](./monthly-promotions.md) for that feature's responsibilities and workflow.

## Start the application and sign in

See the [README](../../../README.md#accounts-and-profiles) for launch and [Demo data](../../reference/demo-data.md#demo-accounts-and-booking-scenarios) for accounts. This document explains feature behavior; the [mapping example](../../contributing/domain-to-persistence-mapping.md) follows the concrete implementation through the layers.

## Account, profile, and session model

An account owns its normalized login email, password verifier, one current role, account status, creation time, and optimistic version. Every account has one required customer profile. Staff-role accounts also have a shared staff profile with a generated employee number. Each profile refers independently to the same account ID; a customer profile remains attached when an account becomes staff.

The [data model](../data-model.md#logical-model) shows these links and reservation ownership through customer ID.

The in-memory authenticated principal contains only account ID and the role read at login. It contains no verifier, password, or persistence entity. Logout, window close, and application exit clear the principal. A role promotion changes authorization after the next login; an already signed-in person keeps the role snapshot from that session. No session table, token, remember-me state, or timeout is introduced.

Passwords use the existing `pbkdf2-sha256$iterations$salt$derivedKey` verifier format with PBKDF2-HMAC-SHA256, 600,000 iterations, a random 16-byte salt, a 32-byte derived key, and unpadded Base64URL encoding. New passwords require 15–128 Unicode code points and matching confirmation before encoding.

## Roles and permissions

Permissions are a fixed Java mapping. Customer permissions include own-profile access, flight operations supplied by other features, and create/cancel/view/pay for the customer's own reservations. Flight Agents inherit customer capabilities and may create customer accounts, list/view/edit customer profiles, view customer reservations and schedules, and modify reservations under the reservation workflow's rules. System Administrators inherit those capabilities and can list accounts, promote roles, and manage flight data under the flight-management workflow's rules.

Every protected application operation checks permission; hiding a tab or button is only a presentation convenience. Each feature must enforce the corresponding checks in its own operations: customer reservation creation/cancellation requires actual ownership, and staff reservation modification requires the explicit staff permission even when the staff member owns that reservation. A staff profile alone never grants authorization.

Only an administrator can promote an account. Allowed transitions are Customer → Flight Agent, Customer → System Administrator, and Flight Agent → System Administrator. [`UserRole.promotionTargets()`](../../../src/business/domain/account/UserRole.java) supplies both the UI choices and service validation; there is no demotion workflow. Promotion does not change customer identity or reservations. The first staff promotion creates one `StaffProfile`; its immutable employee number is `EMP-` followed by the account ID padded with ASCII zeroes to at least six digits. Agent-to-administrator promotion reuses that number.

## Registration and customer details

Self-registration creates an ACTIVE Customer account and required ACTIVE customer profile in one transaction. Contact email initially equals the normalized login email. Staff-assisted registration is an additional entry point using the same fields and always creates a Customer. It requires Flight Agent or Administrator permission and preserves the staff member's session. Neither path changes the role or signs the new account in.

Login email and credentials are not editable through customer management. Owners can edit their own first name, last name, contact email, and optional phone. Agents and administrators can also edit these fields for customer assistance. Contact email must remain valid and nonblank; a blank phone clears it. Updates carry the displayed profile version and reject stale edits rather than overwriting newer data. Roles, account/profile status, staff number, login email, and credentials are outside profile-edit commands.

[`CustomerService.customerIdForAccount`](../../../src/business/application/access/CustomerService.java) is an authorized identity lookup: the owner needs own-profile access and another account's identity requires explicit staff profile-view permission. Flight and reservation operations should resolve customer identity before their own write transaction, or expose the same lookup through that operation's existing repository scope. Do not call an independent transaction from inside another transaction.

## Persistence and upgrades

The [data model](../data-model.md#logical-model) defines account/profile relationships. The [persistence development guide](../../contributing/persistence.md) explains shared mapping, transaction, and migration conventions.

## Integrating another feature

The shared application window owns the account/session and fixed authorization contracts, plus insertion points for other feature tabs. Each feature retains its own workflow and authorization checks. Booking changes, seat selection, and payment UI belong to their respective feature implementations.

Login begins an attempt generation before background work. Authentication loads credentials and required profile state in one short transaction, closes that transaction before PBKDF2 verification, and establishes account ID/role only if the generation is still current. A delayed completion must not restore a logged-out session.

Registration validates and encodes outside the transaction, then atomically creates a Customer account and profile. Self-registration returns to Login; assisted registration returns to Customers while retaining the staff session. Signup does not create staff rows.

## Reservation authorization decision

The PRD's US-08 currently allows customers to modify their own reservations, while the agreed integration rule gives modification to Flight Agents and System Administrators only. Customers still create, cancel, view, and pay for their own reservations; staff access does not grant booking or cancellation for another customer. The reservation feature owner should reconcile US-08 with the agreed permission model before finalizing the modification workflow.

---

## Related documentation

[Documentation index](../../README.md) · [Monthly promotions](./monthly-promotions.md) · [Data model](../data-model.md) · [Demo data](../../reference/demo-data.md) · [Domain-to-persistence example](../../contributing/domain-to-persistence-mapping.md) · [UML diagrams](../uml/README.md)
