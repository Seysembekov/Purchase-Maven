-- No DB row lock is held while calling the external Budget Service.
-- Keep alterations as separate statements for PostgreSQL and H2 test-profile compatibility.
ALTER TABLE purchase_request
    ALTER COLUMN business_key SET DATA TYPE TEXT;

ALTER TABLE purchase_request
    ALTER COLUMN product_name SET DATA TYPE TEXT;

ALTER TABLE purchase_request
    ADD COLUMN approval_in_progress BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE purchase_request
    ADD COLUMN approval_operation_id UUID;

ALTER TABLE purchase_request
    ADD COLUMN approval_started_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE purchase_request
    ADD CONSTRAINT purchase_request_approval_reservation_consistent
        CHECK (
                (approval_in_progress = TRUE AND status = 'SUBMITTED'
                    AND approval_operation_id IS NOT NULL AND approval_started_at IS NOT NULL)
                OR
                (approval_in_progress = FALSE AND approval_operation_id IS NULL AND approval_started_at IS NULL)
            );

-- Existing audit rows (if present from an earlier Purchase Service build) keep their
-- identity and receive a transparent marker for missing historical metadata.
ALTER TABLE purchase_status_history
    ADD COLUMN change_reason VARCHAR(500) NOT NULL DEFAULT 'Legacy status history entry';

ALTER TABLE purchase_status_history
    ADD COLUMN correlation_id VARCHAR(64);
