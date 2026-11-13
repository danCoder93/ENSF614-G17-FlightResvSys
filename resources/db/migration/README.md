# Database migrations

Place versioned, team-authored SQL migrations here using Flyway's `V<number>__description.sql` naming convention.
Applied migrations are append-only: make later schema changes in a new migration instead of editing one already applied.

This directory intentionally starts without a feature schema. Flyway is configured to accept the empty location during
scaffolding; when the first migration is added, verify that it is present in the application resources and distribution.
