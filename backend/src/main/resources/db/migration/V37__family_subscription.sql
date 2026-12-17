-- V37: family-app subscriptions (docs/family-app.md §10). Paywall is off by default (app.family.premium.enabled).
-- Store = RevenueCat (App Store / Google Play), manual = free access granted in the admin.
ALTER TABLE app_family ADD COLUMN premium_store_until  TIMESTAMPTZ;
ALTER TABLE app_family ADD COLUMN premium_manual_until TIMESTAMPTZ;
ALTER TABLE app_family ADD COLUMN premium_manual_note  TEXT;

-- Every RevenueCat webhook as received; event_id makes delivery idempotent (RevenueCat retries).
-- Kept when the family is deleted (no personal data besides the ids), only unlinked.
CREATE TABLE app_subscription_event (
    id          VARCHAR(36)  PRIMARY KEY,
    event_id    VARCHAR(255) NOT NULL UNIQUE,
    family_id   VARCHAR(36)  REFERENCES app_family (id) ON DELETE SET NULL,
    type        VARCHAR(64)  NOT NULL,
    product_id  VARCHAR(255),
    store       VARCHAR(64),
    environment VARCHAR(32),
    expires_at  TIMESTAMPTZ,
    received_at TIMESTAMPTZ  NOT NULL,
    payload     JSONB        NOT NULL
);
CREATE INDEX idx_app_subscription_event_family ON app_subscription_event (family_id, received_at DESC);
