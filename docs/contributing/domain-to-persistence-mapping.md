# Example: domain-to-persistence mapping

This page shows how a login request and account model connect to the existing `user_account` table. It focuses on the mapping and layer flow; it is not a complete login feature. The business account, repository port, mapper, and JPA repository are examples to implement—only the shared persistence entity and schema exist today.

## Architectural flow

```mermaid
flowchart LR
  View[Login view] -->|LoginRequest DTO| UseCase[AuthenticateUser]
  UseCase -->|NormalizedEmail| Port[UserAccountRepository<br/>business interface]
  Port -. implemented by .-> Adapter[JpaUserAccountRepository<br/>data adapter]
  Adapter --> Mapper[Account mapper]
  Mapper --> Entity[UserAccountEntity]
  Entity --> Table[(user_account table)]
  Adapter -->|LoginCredential read model| UseCase
  UseCase --> Verifier[CredentialVerifier]
  UseCase -->|AuthenticatedPrincipal: account id + role| View
```

The view does not talk to JPA. The repository port belongs to the business layer; the adapter implements it in `data`. Mapping happens inside the adapter, so JPA entities never leave the persistence context.

## Keep the three models distinct

- **Request DTO:** `LoginRequest(email, submittedSecret)` carries user input to the use case. It is never stored as a row.
- **Domain model:** `UserAccount` represents account identity, role, and enabled/disabled state. It does not need JPA annotations or a plaintext password field.
- **Persistence model:** the existing [`UserAccountEntity`](../../src/data/jpa/entity/UserAccountEntity.java) maps `account_id`, `email_normalized`, `password_verifier`, `role`, `account_status`, `created_at_utc`, and `version`.
- **Authentication read model:** the repository returns a narrow `LoginCredential` containing the account ID, business role/status, and encoded verifier needed by the use case. It is not the JPA entity and is not returned to the view.

The login request does not map one-to-one to a database row. It supplies an identifier for a lookup; the stored account row is created by the separate registration/account-creation operation. The submitted secret is checked against the stored verifier—it is never written to the table.

## Wire the read path

1. **Define a business-owned repository port.** For example:

   ```java
   public interface UserAccountRepository {
     Optional<LoginCredential> findForAuthentication(NormalizedEmail email);
   }
   ```

   `NormalizedEmail`, `LoginCredential`, role, and account status are feature/business types. Choose names that fit Package A's domain model; do not import `data.jpa.entity.UserRole` into business code.

2. **Translate the request before persistence.** The use case converts the request DTO's email to the canonical value used by both account creation and lookup. The password is not part of the database query:

   ```java
   NormalizedEmail email = emailPolicy.normalize(request.email());
   Optional<LoginCredential> credential = transactions.execute(
       scope -> scope.userAccounts().findForAuthentication(email));
   ```

   `LoginRequest`, `NormalizedEmail`, and the scope are illustrative Package A types, not existing code.

3. **Implement the port in `data`.** Query the existing mapping by its normalized email field:

   ```java
   select account from UserAccountEntity account
   where account.emailNormalized = :email
   ```

   Bind the same canonical email representation used when creating accounts. V1 makes `email_normalized` unique with binary comparison; it does not normalize case for the application.

4. **Map before returning.** Convert the entity ID, stored role/status codes, and verifier to the business read model inside the adapter. Conceptually:

   ```java
   return new LoginCredential(
       new AccountId(entity.getAccountId()),
       mapRole(entity.getRole()),
       mapStatus(entity.getAccountStatus()),
       entity.getPasswordVerifier());
   ```

   The enum conversion functions translate persistence codes to business types. Do not return the entity, proxy, lazy association, or `EntityManager`.

5. **Wire the feature scope at composition.** A feature-owned `LoginRepositoryScope` exposes the account repository. The composition root wires the JPA adapter with the `EntityManager` supplied by `JpaTransactionBoundary<LoginRepositoryScope>`:

   ```java
   TransactionBoundary<LoginRepositoryScope> transactions =
       new JpaTransactionBoundary<>(
           entityManagerFactory,
           entityManager ->
               new LoginRepositoryScopeImpl(
                   new JpaUserAccountRepository(entityManager)));
   ```

   `LoginRepositoryScopeImpl` and `JpaUserAccountRepository` are feature adapters to add; this snippet shows the seam, not existing classes. The use case loads/materializes `LoginCredential` in a short operation; after it closes, the use case invokes `CredentialVerifier` and returns an authenticated principal containing only the account ID and role.

The shared transaction port is [`TransactionBoundary<S>`](../../src/business/interfaces/persistence/TransactionBoundary.java); the JPA implementation is [`JpaTransactionBoundary<S>`](../../src/data/jpa/JpaTransactionBoundary.java). Keep password verification outside the database operation so the SQLite transaction does not remain open during expensive credential checking.

## Map account writes the same way

For registration, the use case first validates the request and obtains an encoded verifier. The data adapter maps the agreed business account fields plus that verifier into `UserAccountEntity`, then persists it through the same shared JPA context. A mapper can make that translation explicit:

```java
private UserAccountEntity toEntity(UserAccount account, String encodedVerifier) {
  return new UserAccountEntity(
      account.email().value(),
      encodedVerifier,
      toStoredRole(account.role()),
      account.createdAt());
}
```

The sample assumes Package A's future `UserAccount` value accessors; convert the business role to the persistence enum inside `data`. On reads for ordinary account management, map the entity to `UserAccount` and omit verifier data. Keep the authentication-only projection narrow.

Do not edit JPA annotations as a substitute for changing the physical schema. [`V1__initial_persistence_schema.sql`](../../resources/db/migration/V1__initial_persistence_schema.sql) defines the current table and constraints; Hibernate schema mutation is disabled. If a feature needs a new column, coordinate and add a new Flyway migration, then update the entity and mapper together.

## Apply this pattern to another table

For each feature model, repeat the boundary rather than passing entities upward:

```text
request/domain model -> business repository port -> data adapter + mapper
                     -> JPA entity -> Flyway-defined table
```

The feature owner defines the domain object and repository contract. The data adapter translates between that contract and the entity. The entity maps the migration. Row-level rules belong in SQL constraints where possible; multi-row business rules belong in the use case's transaction. See the [persistence guide](./persistence.md) for shared migration and transaction conventions.
