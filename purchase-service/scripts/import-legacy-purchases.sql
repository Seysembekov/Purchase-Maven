\set ON_ERROR_STOP on

BEGIN;

DO $$
DECLARE
    source_count BIGINT;
    mapped_count BIGINT;
BEGIN
    SELECT count(*) INTO source_count FROM migration_staging.purchase_request;
    SELECT count(*) INTO mapped_count
      FROM migration_staging.purchase_request s
      JOIN migration_staging.purchase_owner_map m ON m.purchase_id = s.id;
    IF source_count <> mapped_count THEN
        RAISE EXCEPTION 'Owner mapping incomplete: % source rows, % mapped rows', source_count, mapped_count;
    END IF;
END $$;

INSERT INTO purchase_request (
    id, business_key, status, product_name, quantity, price,
    manager_approved, stock_available, delivery_confirmed, created_by, version, created_at
)
SELECT s.id, s.business_key, s.status, s.product_name, s.quantity, s.price,
       s.manager_approved, s.stock_available, s.delivery_confirmed, m.created_by, 0, s.created_at
FROM migration_staging.purchase_request s
JOIN migration_staging.purchase_owner_map m ON m.purchase_id = s.id;

INSERT INTO purchase_status_history (
    id, purchase_id, previous_status, new_status, changed_by, changed_at, change_reason, correlation_id
)
SELECT gen_random_uuid(), p.id, NULL, p.status, 'system:migration', CURRENT_TIMESTAMP,
       'Imported from monolith at cutover; earlier status history was not available', NULL
FROM purchase_request p
JOIN migration_staging.purchase_request s ON s.id = p.id;

COMMIT;
