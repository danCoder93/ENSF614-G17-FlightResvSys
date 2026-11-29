# Database migrations

Place versioned, team-authored SQL migrations here using Flyway's `V<number>__description.sql` naming convention. Applied migrations are append-only: make later schema changes in a new migration instead of editing one already applied.

## Migration catalogue

| Version | Purpose | Compatibility and operational notes |
| --- | --- | --- |
| [V1](./V1__initial_persistence_schema.sql) | Creates the initial shared SQLite schema for accounts, customers, reference data, flights, reservations, simulated payments, and the original promotion tables. | Baseline schema. Do not edit after application; evolve through a later version. |
| [V2](./V2__seed_global_baseline_flight_data.sql) | Adds the aircraft registration key and seeds the global flight, account, reservation, revision, and simulated payment examples. | Seed data is installed once and is not restored on later launches. See [Demo data](../../../docs/reference/demo-data.md) for scope and limitations. |
| [V3](./V3__require_profiles_and_add_staff.sql) | Validates supported profile data, renames the original five seeded accounts to realistic fictional email addresses, adds staff identities, and seeds five additional personas. | SQL assertions abort for incompatible legacy rows; reconcile those records before retrying. Existing account IDs, credentials, roles, customized contact values, and reservation references are preserved. Login emails must already be lowercase; valid Unicode domain letters and digits are supported, while ASCII and Unicode whitespace and malformed domain punctuation are rejected. |
| [V4](./V4__monthly_promotions.sql) | Seeds 12 worldwide destination-oriented promotions and adds customer/month display receipts with optional coupon, discount, and airport metadata. | Retains the legacy database-wide receipt table for compatibility. Coupon validation and fare application belong to the future booking/payment implementation. See the [monthly promotions design](../../../docs/design/features/monthly-promotions.md). |

Flyway is the single migration discovery and execution mechanism. Keep team-authored versioned migrations as SQL in this directory, and keep applied versions immutable. Detailed schema and relationship design belongs in the [data model](../../../docs/design/data-model.md); contributor procedures belong in the [persistence development guide](../../../docs/contributing/persistence.md).

---

## Related documentation

[Documentation index](../../../docs/README.md) · [Data model](../../../docs/design/data-model.md) · [Monthly promotions](../../../docs/design/features/monthly-promotions.md) · [Demo data](../../../docs/reference/demo-data.md) · [Persistence development](../../../docs/contributing/persistence.md)
