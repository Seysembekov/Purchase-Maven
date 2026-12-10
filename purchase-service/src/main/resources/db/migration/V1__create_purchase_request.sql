CREATE TABLE purchase_request (
    id UUID PRIMARY KEY,
    business_key TEXT NOT NULL UNIQUE,
    status VARCHAR(20) NOT NULL,
    product_name TEXT NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    price NUMERIC(12, 2) NOT NULL CHECK (price >= 0),
    manager_approved BOOLEAN NOT NULL DEFAULT FALSE,
    stock_available BOOLEAN NOT NULL DEFAULT FALSE,
    delivery_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    created_by VARCHAR(100) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT purchase_request_status_known
        CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'ORDERED', 'COMPLETED'))
);

CREATE INDEX idx_purchase_request_created_by ON purchase_request (created_by);
CREATE INDEX idx_purchase_request_status ON purchase_request (status);
