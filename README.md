# Purchase Management

## Project goal

Purchase Management is a Java 21 project that demonstrates
purchase lifecycle rules, JPA persistence, and database migrations.

The project uses Spring Boot, Hibernate, JPA, PostgreSQL, and Flyway.

The project exposes REST APIs for authentication, purchase management, and budget checks.

## Purchase model

A purchase contains:

- UUID identifier
- unique business key
- product name
- quantity
- price
- manager approval flag
- stock availability flag
- delivery confirmation flag
- status

## Status lifecycle

DRAFT -> SUBMITTED -> APPROVED -> ORDERED -> COMPLETED

Allowed transitions:

| From      | To        | Result  |
|-----------|-----------|---------|
| DRAFT     | SUBMITTED | Allowed |
| SUBMITTED | APPROVED  | Allowed |
| APPROVED  | ORDERED   | Allowed |
| ORDERED   | COMPLETED | Allowed |

Other transitions are forbidden.

## Business rules

- A product name is required before submission.
- Quantity must be greater than zero.
- Price cannot be negative.
- Manager approval is required before APPROVED.
- Stock must be available before ORDERED.
- Delivery must be confirmed before COMPLETED.

## Architecture

### Domain

Contains Purchase, PurchaseId, statuses, policies, and rules.
It does not depend on JPA.

### Persistence

PurchaseEntity maps the PostgreSQL table.
PurchaseMapper translates between the domain model and the entity.
PurchaseJpa uses EntityManager for database operations.

### Service

PurchaseService validates transitions and controls registration
transactions. Duplicate business keys are translated to
DuplicatePurchase.

### Database migrations

Flyway owns the schema through:

src/main/resources/db/migration/V1__create_purchase_request.sql

Hibernate uses ddl-auto=validate.
Hibernate does not create or update the schema.

## Transaction tests

The project checks two scenarios:

1. Two inserts with the same business key inside one transaction
   must roll back, leaving zero records.

2. A successful first registration remains committed when a
   separate second registration fails, leaving one record.

## Run tests

Make sure PostgreSQL is running and the database connection
matches application.properties or the DB_* environment variables.

Run:

mvn -q verify

## Database-backed JWT authentication

Authentication is stored in PostgreSQL using JPA entities and Flyway migration `V2__create_auth_tables.sql`.

- `UserEntity` maps to `app_user`; `UserRepository` reads/writes users.
- `RefreshTokenEntity` maps to `refresh_token`; `RefreshTokenRepository` reads/writes refresh tokens.
- `DatabaseUserDetailsService` loads users for Spring Security password authentication.
- `AuthService` registers, logs in, rotates refresh tokens, and logs out.

Flyway creates the tables at application startup. Hibernate is configured with `ddl-auto: validate`, so Hibernate validates the schema but does not create it. Keep the existing `V1` migration unchanged.

Authentication endpoints:

- `POST /api/v1/auth/register` — create a REQUESTER user and return a token pair.
- `POST /api/v1/auth/login` — verify credentials and return a token pair.
- `POST /api/v1/auth/refresh` — accept `{ "refreshToken": "..." }`, revoke the old refresh token and return a new pair.
- `POST /api/v1/auth/logout` — accept `{ "refreshToken": "..." }` and revoke it.

Use the access token on protected API requests as `Authorization: Bearer <accessToken>`. The refresh token is a separate opaque value sent only to the refresh/logout endpoints. Only its SHA-256 hash is stored in the database.

Run `mvn clean spring-boot:run` after replacing the project files. To verify the migration, run this query in the `css` database:

```sql
SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'public'
ORDER BY table_name;
```

Expected tables include `app_user`, `purchase_request`, `refresh_token`, and `flyway_schema_history`.


## Budget Service

The Budget Service is a separate Spring Boot application used by Purchase Service before a manager approves a purchase.

It provides:

- `POST /api/v1/budget/check` — checks whether the total amount for one purchase is within the configured limit.
- `GET /actuator/health` — health endpoint used by Docker Compose.

The service receives the purchase ID, business key, and total amount. It returns HTTP 200 when the amount is accepted and HTTP 422 when it is above the configured limit. Invalid request data returns HTTP 400.

The maximum amount is configured with `BUDGET_MAX_AMOUNT`. Purchase Service has its own local limit, configured with `PURCHASE_BUDGET_MAX_AMOUNT`. Both default to `1000000.00`, but they can be set separately.

Inside Docker Compose, Purchase Service calls Budget Service at `http://budget-service:9090`. The Budget Service port is not published to the host; it is available only on the internal Compose network.

This version checks the limit for each purchase independently. It does not maintain a shared remaining balance or reserve money across multiple purchases.
