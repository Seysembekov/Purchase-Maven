CREATE INDEX idx_refresh_token_user_id ON refresh_token(user_id);
CREATE INDEX idx_refresh_token_expiry ON refresh_token(expires_at);
CREATE INDEX idx_refresh_token_revoked_expiry ON refresh_token(revoked, expires_at);
