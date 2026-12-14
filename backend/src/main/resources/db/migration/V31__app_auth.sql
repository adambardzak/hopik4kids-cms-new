-- V31: passwordless sign-in for the family app (docs/family-app.md §2, §4.7).

-- One-time 6-digit code; only its hash is stored. 10 min TTL, max 5 attempts, single use.
CREATE TABLE app_login_code (
    id         VARCHAR(36)  PRIMARY KEY,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    email      VARCHAR(255) NOT NULL,
    code_hash  VARCHAR(255) NOT NULL,
    expires_at TIMESTAMPTZ  NOT NULL,
    attempts   INTEGER      NOT NULL DEFAULT 0,
    used_at    TIMESTAMPTZ
);
CREATE INDEX idx_app_login_code_email ON app_login_code (email);

-- Opaque 256-bit bearer token; only its SHA-256 hash is stored. 90 days, extended on use.
CREATE TABLE app_session (
    id           VARCHAR(36) PRIMARY KEY,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,
    parent_id    VARCHAR(36) NOT NULL REFERENCES app_parent (id) ON DELETE CASCADE,
    token_hash   VARCHAR(64) NOT NULL UNIQUE,
    expires_at   TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ
);
CREATE INDEX idx_app_session_parent ON app_session (parent_id);

-- Expo push token of a parent's device.
CREATE TABLE app_push_token (
    id         VARCHAR(36)  PRIMARY KEY,
    created_at TIMESTAMPTZ  NOT NULL,
    updated_at TIMESTAMPTZ  NOT NULL,
    parent_id  VARCHAR(36)  NOT NULL REFERENCES app_parent (id) ON DELETE CASCADE,
    token      VARCHAR(255) NOT NULL UNIQUE,
    platform   VARCHAR(20)  NOT NULL
);
CREATE INDEX idx_app_push_token_parent ON app_push_token (parent_id);
