-- Denylist for logout: a JWT cannot be "deleted", so its unique id (jti) is stored until the token
-- would have expired anyway. Expired rows are purged by RevokedTokenCleanup.
CREATE TABLE revoked_tokens (
    jti        VARCHAR(64) PRIMARY KEY,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_revoked_tokens_expires ON revoked_tokens (expires_at);
