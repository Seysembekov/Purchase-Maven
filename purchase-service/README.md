# Purchase Service

Purchase Service owns the purchase request lifecycle and its PostgreSQL database, `purchase_db`. It supports the statuses `DRAFT`, `SUBMITTED`, `APPROVED`, `ORDERED`, and `COMPLETED`.

The service runs on internal port `8080`. In the unified deployment, Nginx routes `/api/v1/purchases/**` to this service.

Flyway applies the versioned SQL migrations from `src/main/resources/db/migration` at application startup. Hibernate is configured to validate the schema rather than create or modify tables.

The service requires the Purchase database settings and the shared JWT issuer and secret. The per-purchase budget limit is configured with `PURCHASE_BUDGET_MAX_AMOUNT` (default: `1000000.00`); approval checks this limit inside Purchase Service and does not call an external Budget Service.

Legacy database-import SQL utilities, when present under `scripts/`, are separate one-time data-transfer tools. They are not Flyway schema migrations and must not be run as part of a fresh deployment.
