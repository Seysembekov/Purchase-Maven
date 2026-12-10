# Auth Service

Auth Service manages user accounts, password hashes, roles, access tokens, and refresh-token sessions. It owns the `identity_db` PostgreSQL database.

The service runs on internal port `8080`. In the unified deployment, Nginx routes `/api/v1/auth/**`, `/api/v1/users/**`, and `/api/me` to this service.

Flyway applies the versioned SQL migrations from `src/main/resources/db/migration` at application startup. Hibernate is configured to validate the schema rather than create or modify tables.

The service requires the Auth database connection settings and the shared JWT issuer and secret supplied through the root environment configuration.
