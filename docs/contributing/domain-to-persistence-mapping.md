# Example: domain-to-persistence mapping

This page follows the implemented login and registration paths. Use it as a concrete example of the project's layer boundaries; the [accounts and access design](../design/features/accounts-and-access.md) covers account/profile policy and integration with other features.

## Architectural flow

```mermaid
flowchart LR
  View[LoginPanel] -->|email and password snapshot| Frame[AccessFrame]
  Frame -->|background operation| UseCase[AuthenticationService]
  UseCase -->|short transaction| Scope[AccessRepositoryScope]
  Scope --> Port[AccountRepository]
  Port -. implemented by .-> Adapter[JpaAccountRepository]
  Adapter --> Entity[UserAccountEntity]
  Entity --> Table[(user_account)]
  Adapter -->|LoginCredential| UseCase
  UseCase -->|after transaction closes| Verifier[PasswordService]
  UseCase -->|AuthenticatedPrincipal| Frame
```

The view does not talk to JPA. Repository ports belong to the business layer; adapters implement them in `data`. The login transaction also checks the required customer and staff profiles before returning materialized snapshots.

## Keep the three models distinct

- **Submitted input:** the login panel supplies email and a password array. Registration uses a secret-owning `RegistrationService.Command`. Neither input is a database row; worker cleanup clears submitted password snapshots.
- **Domain model:** [`UserAccount`](../../src/business/domain/account/UserAccount.java) represents account identity, role, status, creation time, and version. It contains no JPA annotations or password verifier. [`CustomerProfile`](../../src/business/domain/customer/CustomerProfile.java) holds the associated personal details.
- **Persistence model:** [`UserAccountEntity`](../../src/data/jpa/entity/UserAccountEntity.java) maps the stored account fields, including the encoded verifier. Entity relationships stay inside the persistence context.
- **Authentication read model:** [`AccountRepository.LoginCredential`](../../src/business/interfaces/access/AccountRepository.java) contains only account ID, business role/status, and the encoded verifier needed for authentication. It is never returned to the view; the session receives a secret-free `AuthenticatedPrincipal`.

Login looks up an existing account and verifies the submitted password. Registration creates the account and profile; login does not write the submitted password to a row.

## Wire the read path

1. **Define a business-owned repository port.** [`AccountRepository`](../../src/business/interfaces/access/AccountRepository.java) exposes the authentication lookup:

   ```java
   Optional<LoginCredential> findForAuthentication(String normalizedEmail);
   ```

   Roles and statuses are business enums, shared by the domain records and JPA mappings. Application code does not import persistence entities.

2. **Translate the input before persistence.** [`AuthenticationService`](../../src/business/application/access/AuthenticationService.java) uses `EmailPolicy.normalizeLogin(email)` before entering `TransactionBoundary<AccessRepositoryScope>`. Inside that transaction, it reads the credential and verifies the account/profile state. The password is not part of the query.

3. **Implement the port in `data`.** [`JpaAccountRepository`](../../src/data/jpa/access/JpaAccountRepository.java) binds the normalized email to this query:

   ```jpql
   select account from UserAccountEntity account
   where account.emailNormalized = :email
   ```

   The same normalization policy applies during registration. The unique database column uses binary comparison; SQL does not normalize email for the application.

4. **Map before returning.** The authentication lookup constructs `LoginCredential` from the entity's ID, role, account status, and verifier. Ordinary account/profile operations use [`AccessMapper`](../../src/data/jpa/access/AccessMapper.java) to return immutable domain snapshots without credentials. Invalid stored personal details become `ACCOUNT_DATA_UNAVAILABLE`, rather than a validation prompt for the login form. Do not return an entity, proxy, lazy association, or `EntityManager`.

5. **Wire the feature scope at composition.** [`FlightReservationApplication`](../../src/presentation/FlightReservationApplication.java) creates the shared boundary:

   ```java
   TransactionBoundary<AccessRepositoryScope> transactions =
       new JpaTransactionBoundary<>(entityManagerFactory, JpaAccessRepositoryScope::new);
   ```

   [`JpaAccessRepositoryScope`](../../src/data/jpa/access/JpaAccessRepositoryScope.java) supplies account, customer-profile, and staff-profile adapters using that transaction's single `EntityManager`.

After the transaction closes, authentication calls `PasswordService.verify`. The [`Pbkdf2PasswordService`](../../src/data/security/Pbkdf2PasswordService.java) adapter verifies the stored format. A successful result establishes a principal only if the login attempt's session generation is still current; a delayed completion cannot restore a logged-out session.

## Map account writes the same way

[`RegistrationService`](../../src/business/application/access/RegistrationService.java) normalizes email, constructs validated `PersonalDetails`, checks the password and confirmation, and obtains an encoded verifier before opening the write transaction. Both self-registration and authorized staff-assisted registration use the same creation path:

```java
return transactions.execute(scope -> {
  var account = scope.accounts().insertCustomer(email, encodedVerifier, now);
  var profile = scope.customers().insert(account.accountId(), details, now);
  return new Receipt(account.accountId(), profile.customerId(), email);
});
```

The repositories persist `UserAccountEntity` and `CustomerProfileEntity` in the same context. A failure rolls back both writes. Registration always assigns the Customer role; administrator promotion is a separate operation. Profile updates accept only `PersonalDetails` and the displayed version, keeping credentials and role changes outside the edit command.

Do not edit JPA annotations as a substitute for changing the physical schema. Flyway owns schema changes;

## Apply this pattern to another table

For each feature model, repeat the boundary:

```text
request/domain model -> business repository port -> data adapter + mapper
                     -> JPA entity -> Flyway-defined table
```

The feature owner defines the domain object and repository contract. The data adapter translates between that contract and the entity. The entity maps the migrations. Row-level rules belong in database constraints where possible; multi-row business rules belong in the use case's transaction. See the [persistence guide](./persistence.md) for shared migration and transaction conventions.

---

## Related documentation

[Documentation index](../README.md) · [Accounts and access](../design/features/accounts-and-access.md) · [Code organization](./code-organization.md) · [Persistence development](./persistence.md) · [Data model](../design/data-model.md)
