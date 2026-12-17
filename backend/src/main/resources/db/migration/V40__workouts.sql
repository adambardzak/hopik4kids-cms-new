-- V40: Hopík v2 workouts, feed and wardrobe (docs/app-v2.md §2, §3, §6).

-- Challenge audience (non-empty set of profile kinds, comma-separated) and the workout types a
-- workout_* challenge counts (null = all). v1 challenges stay visible to everyone.
ALTER TABLE challenge ADD COLUMN audiences     VARCHAR(64)  NOT NULL DEFAULT 'ADULT,KINDERGARTEN,SCHOOL';
ALTER TABLE challenge ADD COLUMN workout_types VARCHAR(100);

-- A workout imported from Apple Health / Health Connect or recorded in the app. Deleting only sets
-- deleted_at (a deleted import is never imported again); the household's deletion removes the rows.
CREATE TABLE workout (
    id                   VARCHAR(36)  PRIMARY KEY,
    created_at           TIMESTAMPTZ  NOT NULL,
    updated_at           TIMESTAMPTZ  NOT NULL,
    family_id            VARCHAR(36)  NOT NULL REFERENCES app_family (id),
    source               VARCHAR(20)  NOT NULL,  -- HEALTHKIT | HEALTH_CONNECT | APP
    external_id          VARCHAR(128),           -- record id in Health; dedup of imports
    type                 VARCHAR(10)  NOT NULL,  -- RUN | RIDE | WALK | HIKE | GYM | OTHER
    started_at           TIMESTAMPTZ  NOT NULL,
    ended_at             TIMESTAMPTZ  NOT NULL,
    duration_sec         INTEGER      NOT NULL,
    moving_sec           INTEGER,
    distance_m           INTEGER,
    elevation_gain_m     INTEGER,
    avg_heart_rate       INTEGER,
    max_heart_rate       INTEGER,
    calories             INTEGER,
    title                VARCHAR(80),
    route                TEXT,                   -- Google encoded polyline (precision 5), null without GPS
    route_bbox           VARCHAR(100),           -- "minLat,minLng,maxLat,maxLng"
    created_by_parent_id VARCHAR(36)  REFERENCES app_parent (id) ON DELETE SET NULL,
    deleted_at           TIMESTAMPTZ,
    CONSTRAINT uq_workout_external UNIQUE (family_id, external_id),
    CONSTRAINT ck_workout_times CHECK (started_at < ended_at)
);
CREATE INDEX idx_workout_family ON workout (family_id, started_at DESC);
CREATE INDEX idx_workout_started ON workout (started_at DESC) WHERE deleted_at IS NULL;

-- Who did it; xp_awarded is what the profile got for it (after the per-workout and per-day caps).
CREATE TABLE workout_participant (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    workout_id VARCHAR(36) NOT NULL REFERENCES workout (id) ON DELETE CASCADE,
    profile_id VARCHAR(36) NOT NULL REFERENCES app_profile (id) ON DELETE CASCADE,
    xp_awarded INTEGER     NOT NULL DEFAULT 0,
    CONSTRAINT uq_workout_participant UNIQUE (workout_id, profile_id)
);
CREATE INDEX idx_workout_participant_profile ON workout_participant (profile_id);

-- Photos (adult workouts only, max 4) live in the media table, re-encoded without EXIF.
CREATE TABLE workout_photo (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    workout_id VARCHAR(36) NOT NULL REFERENCES workout (id) ON DELETE CASCADE,
    media_id   VARCHAR(36) NOT NULL REFERENCES media (id),
    position   INTEGER     NOT NULL,
    removed_at TIMESTAMPTZ,                      -- hidden by an admin after a report
    removed_by VARCHAR(36)                       -- admin user id
);
CREATE INDEX idx_workout_photo_workout ON workout_photo (workout_id, position);

CREATE TABLE workout_reaction (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    workout_id VARCHAR(36) NOT NULL REFERENCES workout (id) ON DELETE CASCADE,
    profile_id VARCHAR(36) NOT NULL REFERENCES app_profile (id) ON DELETE CASCADE,
    kind       VARCHAR(10) NOT NULL,             -- STRONG | FIRE | CLAP
    CONSTRAINT uq_workout_reaction UNIQUE (workout_id, profile_id, kind)
);

-- Reported workout or photo; the admin removes it or dismisses the report.
CREATE TABLE content_report (
    id                    VARCHAR(36) PRIMARY KEY,
    created_at            TIMESTAMPTZ NOT NULL,
    updated_at            TIMESTAMPTZ NOT NULL,
    workout_id            VARCHAR(36) NOT NULL REFERENCES workout (id) ON DELETE CASCADE,
    photo_id              VARCHAR(36) REFERENCES workout_photo (id) ON DELETE CASCADE, -- null = whole workout
    reported_by_parent_id VARCHAR(36) REFERENCES app_parent (id) ON DELETE SET NULL,
    reason                VARCHAR(20) NOT NULL,  -- INAPPROPRIATE | SPAM | PRIVACY | OTHER
    note                  VARCHAR(500),
    status                VARCHAR(20) NOT NULL DEFAULT 'OPEN', -- OPEN | REMOVED | DISMISSED
    resolved_by           VARCHAR(36),           -- admin user id
    resolved_at           TIMESTAMPTZ
);
CREATE INDEX idx_content_report_status ON content_report (status, created_at);

-- Clothes and accessories for Hopík, unlocked by level. The app draws items by key and ignores unknown keys.
CREATE TABLE wardrobe_item (
    id           VARCHAR(36) PRIMARY KEY,
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,
    key          VARCHAR(40) NOT NULL UNIQUE,
    slot         VARCHAR(10) NOT NULL,           -- HAT | GLASSES | SCARF | SHIRT | SHOES | COLOR
    name         VARCHAR(60) NOT NULL,
    unlock_level INTEGER     NOT NULL,
    active       BOOLEAN     NOT NULL DEFAULT true,
    CONSTRAINT ck_wardrobe_level CHECK (unlock_level >= 1)
);

INSERT INTO wardrobe_item (id, created_at, updated_at, key, slot, name, unlock_level) VALUES
    (gen_random_uuid()::text, now(), now(), 'color-sun',      'COLOR',   'Sluníčková barva',   1),
    (gen_random_uuid()::text, now(), now(), 'color-sky',      'COLOR',   'Nebeská barva',      1),
    (gen_random_uuid()::text, now(), now(), 'cap-red',        'HAT',     'Červená kšiltovka',  2),
    (gen_random_uuid()::text, now(), now(), 'headband-green', 'HAT',     'Zelená čelenka',     3),
    (gen_random_uuid()::text, now(), now(), 'glasses-round',  'GLASSES', 'Kulaté brýle',       4),
    (gen_random_uuid()::text, now(), now(), 'scarf-striped',  'SCARF',   'Pruhovaná šála',     5),
    (gen_random_uuid()::text, now(), now(), 'color-berry',    'COLOR',   'Borůvková barva',    6),
    (gen_random_uuid()::text, now(), now(), 'cap-backwards',  'HAT',     'Kšiltovka obráceně', 7),
    (gen_random_uuid()::text, now(), now(), 'glasses-sport',  'GLASSES', 'Sportovní brýle',    8),
    (gen_random_uuid()::text, now(), now(), 'medal-gold',     'SHIRT',   'Zlatá medaile',      10),
    (gen_random_uuid()::text, now(), now(), 'crown',          'HAT',     'Koruna',             15);

-- What a profile's Hopík wears: one item per slot.
CREATE TABLE profile_outfit (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    profile_id VARCHAR(36) NOT NULL REFERENCES app_profile (id) ON DELETE CASCADE,
    slot       VARCHAR(10) NOT NULL,
    item_key   VARCHAR(40) NOT NULL,
    CONSTRAINT uq_profile_outfit UNIQUE (profile_id, slot)
);
