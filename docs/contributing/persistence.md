# Persistence development

## Schema ownership

SQLite is accessed through the shared Xerial `DataSource`. Flyway runs before Hibernate and is the only mechanism that changes a persistent schema. Hibernate automatic schema creation and update stay disabled. Keep JPA mappings consistent with the versioned SQL migration that defines the schema.

The initial schema is [`V1__initial_persistence_schema.sql`](../../resources/db/migration/V1__initial_persistence_schema.sql). Feature changes normally go in new files under [`resources/db/migration/`](../../resources/db/migration/) named `V<number>__description.sql`. For a Java migration, follow [V3's pattern](../../src/data/sqlite/migration/V3__require_profiles_and_add_staff.java): use Flyway's supplied connection and register it in [`DatabaseMigrator`](../../src/data/sqlite/DatabaseMigrator.java). Coordinate migration numbering and shared schema changes with affected package owners. Applied migrations are append-only: roll changes forward with a new migration; do not edit an applied version.

V3 requires linked customer profiles and adds staff identities while preserving existing accounts and reservation references. Its guards enforce required account/contact fields without rebuilding the original table; do not replace the documented physical nullability with JPA-only schema changes. See the [access migration boundary](../design/package-a-access.md#persistence-upgrade-and-migration-boundary) for upgrade and reconciliation rules.

## Add mappings

1. Keep business-domain objects plain and independent of JPA.
2. Add persistence entities, converters, and handwritten conversions under `src/data/` as the feature model is agreed.
3. Keep persistence-unit settings in [`persistence.xml.template`](../../resources/META-INF/persistence.xml.template). The build generates the managed-class descriptor from compiled entity annotations; do not edit or commit the generated descriptor.
4. Use the shared `DataSource` and existing persistence composition root. The application owns one `EntityManagerFactory`; close it at shutdown and scope each `EntityManager` to its operation. Do not create a second database bootstrap path.

For a focused example showing how a login request/domain account maps through a business repository port and JPA adapter to `user_account`, see the [domain-to-persistence mapping example](./domain-to-persistence-mapping.md).

## Share a transaction across repositories

For one use case that writes through multiple repositories, use `business.interfaces.persistence.TransactionBoundary<S>` with a feature-owned repository-scope interface `S`. `data.jpa.JpaTransactionBoundary<S>` constructs the scope's adapters from one `EntityManager` inside one resource-local transaction.

Repositories in that scope must not begin or commit transactions, keep a global or cross-thread `EntityManager`, or return JPA entities/proxies to application or domain code. The use case owns the operation; the transaction boundary commits on success and rolls back when the operation fails.

## Persistence checks

Use a temporary SQLite database for data-layer tests (for example, JUnit `@TempDir`); never point tests at a developer's normal database. Cover the mappings, constraints, queries, and transaction behavior the feature adds.

Use `InstantUtcMillisConverter` for canonical UTC millisecond timestamps, `LocalDateIsoConverter` for ISO local dates stored as text, and `BooleanIntegerConverter` for SQLite integer booleans. A compatibility probe found that direct `LocalDate` mapping to `TEXT` did not round-trip with the pinned Hibernate SQLite dialect; use the explicit converter and verify mappings against the actual schema. Keep entity metadata aligned with the migration. Verify migration discovery and packaging when changing migration resources; a run with no pending migrations alone does not prove the migration was packaged.
