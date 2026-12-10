\set ON_ERROR_STOP on

CREATE SCHEMA IF NOT EXISTS migration_staging;

CREATE TABLE IF NOT EXISTS migration_staging.purchase_request (
    id UUID PRIMARY KEY,
    business_key TEXT NOT NULL,
    status TEXT NOT NULL,
    product_name TEXT NOT NULL,
    quantity INTEGER NOT NULL,
    price NUMERIC(12,2) NOT NULL,
    manager_approved BOOLEAN NOT NULL,
    stock_available BOOLEAN NOT NULL,
    delivery_confirmed BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE IF NOT EXISTS migration_staging.purchase_owner_map (
    purchase_id UUID PRIMARY KEY,
    created_by VARCHAR(100) NOT NULL CHECK (length(trim(created_by)) > 0)
);
