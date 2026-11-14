# Database migrations

Place versioned, team-authored SQL migrations here using Flyway's `V<number>__description.sql` naming convention.
Applied migrations are append-only: make later schema changes in a new migration instead of editing one already applied.

`V1__initial_persistence_schema.sql` creates the shared starter schema. Feature packages may refine their tables and
add schema only through a coordinated, later versioned migration. Applied migrations are append-only: never edit a
migration that has been applied to a persistent database. Verify migration discovery in tests and packaged
distributions when runtime resource packaging changes.
