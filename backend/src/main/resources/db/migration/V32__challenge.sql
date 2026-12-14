-- V32: weekly movement challenges for the family app (docs/family-app.md §3, §4.2).
-- Days are Europe/Prague calendar days; sync_grace_until is the moment after which uploads stop counting.

CREATE TABLE challenge (
    id               VARCHAR(36)  PRIMARY KEY,
    created_at       TIMESTAMPTZ  NOT NULL,
    updated_at       TIMESTAMPTZ  NOT NULL,
    type             VARCHAR(20)  NOT NULL,                  -- STEPS | DISTANCE | MANUAL
    title            VARCHAR(200) NOT NULL,
    description      TEXT         NOT NULL DEFAULT '',
    goal_kind        VARCHAR(20)  NOT NULL,                  -- TOTAL | DAILY | MANUAL
    target           INTEGER,                                -- TOTAL: steps or meters over the period
    daily_target     INTEGER,                                -- DAILY: steps or meters per day
    required_days    INTEGER,                                -- DAILY: days that must hit daily_target
    starts_on        DATE         NOT NULL,
    ends_on          DATE         NOT NULL,
    sync_grace_until TIMESTAMPTZ  NOT NULL,
    points           INTEGER      NOT NULL,
    sponsor_id       VARCHAR(36),                            -- FK to sponsor added with sponsors (phase 3)
    status           VARCHAR(20)  NOT NULL DEFAULT 'DRAFT',  -- DRAFT | PUBLISHED | ARCHIVED
    published_at     TIMESTAMPTZ,
    CONSTRAINT ck_challenge_dates CHECK (starts_on <= ends_on),
    CONSTRAINT ck_challenge_points CHECK (points >= 0)
);
CREATE INDEX idx_challenge_status_dates ON challenge (status, starts_on, ends_on);

-- One row per family that took part; frozen once completed or failed.
CREATE TABLE challenge_progress (
    id             VARCHAR(36) PRIMARY KEY,
    created_at     TIMESTAMPTZ NOT NULL,
    updated_at     TIMESTAMPTZ NOT NULL,
    challenge_id   VARCHAR(36) NOT NULL REFERENCES challenge (id),
    family_id      VARCHAR(36) NOT NULL REFERENCES app_family (id),
    source         VARCHAR(20) NOT NULL,                     -- HEALTHKIT | HEALTH_CONNECT | MANUAL
    current        INTEGER     NOT NULL DEFAULT 0,
    target         INTEGER     NOT NULL,
    completed_days INTEGER,
    status         VARCHAR(20) NOT NULL,                     -- IN_PROGRESS | COMPLETED | FAILED
    completed_at   TIMESTAMPTZ,
    CONSTRAINT uq_challenge_progress UNIQUE (challenge_id, family_id)
);
CREATE INDEX idx_challenge_progress_family ON challenge_progress (family_id);
