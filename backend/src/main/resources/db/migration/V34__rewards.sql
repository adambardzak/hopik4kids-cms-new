-- V34: rewards for the family app (docs/family-app.md §3, §4.4, §4.5): sponsors, rewards, discount codes,
-- redemptions. Images reuse the media table.

CREATE TABLE sponsor (
    id            VARCHAR(36)  PRIMARY KEY,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    name          VARCHAR(200) NOT NULL,
    logo_media_id VARCHAR(36)  REFERENCES media (id) ON DELETE SET NULL,
    website_url   VARCHAR(500)
);

CREATE TABLE reward (
    id              VARCHAR(36)  PRIMARY KEY,
    created_at      TIMESTAMPTZ  NOT NULL,
    updated_at      TIMESTAMPTZ  NOT NULL,
    type            VARCHAR(20)  NOT NULL,                  -- CODE | PHYSICAL
    title           VARCHAR(200) NOT NULL,
    description     TEXT         NOT NULL DEFAULT '',
    image_media_id  VARCHAR(36)  REFERENCES media (id) ON DELETE SET NULL,
    price_points    INTEGER      NOT NULL,
    sponsor_id      VARCHAR(36)  REFERENCES sponsor (id),
    stock_left      INTEGER,                                -- NULL = unlimited
    available_until TIMESTAMPTZ,
    pickup_days     INTEGER,                                -- PHYSICAL; NULL = app.family.pickup-days
    status          VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',  -- DRAFT | PUBLISHED | ARCHIVED
    CONSTRAINT ck_reward_price CHECK (price_points > 0),
    CONSTRAINT ck_reward_stock CHECK (stock_left IS NULL OR stock_left >= 0)
);
CREATE INDEX idx_reward_status ON reward (status);

-- family_id is nulled when a family is deleted: the row stays for accounting, without a link to the person.
CREATE TABLE redemption (
    id                VARCHAR(36) PRIMARY KEY,
    created_at        TIMESTAMPTZ NOT NULL,
    updated_at        TIMESTAMPTZ NOT NULL,
    reward_id         VARCHAR(36) NOT NULL REFERENCES reward (id),
    family_id         VARCHAR(36) REFERENCES app_family (id),
    status            VARCHAR(20) NOT NULL,  -- PENDING_PICKUP | HANDED_OVER | CODE_ISSUED | CODE_USED | EXPIRED | CANCELLED
    points_spent      INTEGER     NOT NULL,
    code              VARCHAR(100),
    pickup_token_hash VARCHAR(64) UNIQUE,    -- SHA-256 of the QR token, for scanning
    pickup_token      TEXT,                  -- the token AES-GCM encrypted; the app shows it again
    pickup_deadline   TIMESTAMPTZ,
    handed_over_by    VARCHAR(36),           -- admin user id
    handed_over_at    TIMESTAMPTZ
);
CREATE INDEX idx_redemption_family ON redemption (family_id, created_at);
CREATE INDEX idx_redemption_status ON redemption (status, pickup_deadline);

CREATE TABLE reward_code (
    id            VARCHAR(36)  PRIMARY KEY,
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    reward_id     VARCHAR(36)  NOT NULL REFERENCES reward (id) ON DELETE CASCADE,
    code          VARCHAR(100) NOT NULL,
    redemption_id VARCHAR(36)  UNIQUE REFERENCES redemption (id),
    CONSTRAINT uq_reward_code UNIQUE (reward_id, code)
);
CREATE INDEX idx_reward_code_free ON reward_code (reward_id) WHERE redemption_id IS NULL;

-- FKs deferred in V32/V33.
ALTER TABLE challenge ADD CONSTRAINT fk_challenge_sponsor FOREIGN KEY (sponsor_id) REFERENCES sponsor (id);
ALTER TABLE points_ledger ADD CONSTRAINT fk_points_ledger_redemption
    FOREIGN KEY (redemption_id) REFERENCES redemption (id) ON DELETE SET NULL;
-- A redemption is refunded at most once.
CREATE UNIQUE INDEX uq_points_ledger_refund ON points_ledger (redemption_id)
    WHERE reason = 'REDEMPTION_REFUND';
