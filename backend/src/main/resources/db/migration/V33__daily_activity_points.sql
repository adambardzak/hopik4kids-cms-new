-- V33: daily activity totals and the points ledger (docs/family-app.md §3, §4.1).

-- The only health data that leaves the phone: one row per family and Prague day.
CREATE TABLE daily_activity (
    id              VARCHAR(36) PRIMARY KEY,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    family_id       VARCHAR(36) NOT NULL REFERENCES app_family (id),
    date            DATE        NOT NULL,
    steps           INTEGER     NOT NULL,
    distance_meters INTEGER     NOT NULL,
    source          VARCHAR(20) NOT NULL,                    -- HEALTHKIT | HEALTH_CONNECT
    CONSTRAINT uq_daily_activity UNIQUE (family_id, date)
);

-- Balance = sum(delta); never stored on its own.
CREATE TABLE points_ledger (
    id            VARCHAR(36) PRIMARY KEY,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    family_id     VARCHAR(36) NOT NULL REFERENCES app_family (id),
    delta         INTEGER     NOT NULL,
    reason        VARCHAR(30) NOT NULL,  -- CHALLENGE_COMPLETED | REDEMPTION | REDEMPTION_REFUND | ADMIN_ADJUSTMENT
    challenge_id  VARCHAR(36) REFERENCES challenge (id),
    redemption_id VARCHAR(36),           -- FK to redemption added with rewards (phase 3)
    note          TEXT,
    created_by    VARCHAR(36)            -- admin user for ADMIN_ADJUSTMENT
);
CREATE INDEX idx_points_ledger_family ON points_ledger (family_id, created_at);
-- A challenge pays out at most once per family.
CREATE UNIQUE INDEX uq_points_ledger_challenge ON points_ledger (challenge_id, family_id)
    WHERE reason = 'CHALLENGE_COMPLETED';
