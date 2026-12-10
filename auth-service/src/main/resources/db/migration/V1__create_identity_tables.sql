CREATE TABLE app_user (
    id UUID PRIMARY KEY,
    username VARCHAR(32) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'REQUESTER',
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT app_user_role_check CHECK (role IN ('REQUESTER', 'MANAGER')),
    CONSTRAINT app_user_username_check CHECK (username ~ '^[A-Za-z0-9._-]{3,32}$')
);

CREATE TABLE refresh_token (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT refresh_token_hash_check CHECK (token_hash ~ '^[0-9a-f]{64}$')
);
