-- V41: a second parent joins a household by invite code, and workout photos leave the public media store
-- (docs/app-v2.md §3.7, §3.9).

-- One open invite per household at a time: a new one replaces the old. 6 characters, 24 h, single use.
CREATE TABLE app_household_invite (
    id                   VARCHAR(36) PRIMARY KEY,
    created_at           TIMESTAMPTZ NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL,
    family_id            VARCHAR(36) NOT NULL REFERENCES app_family (id) ON DELETE CASCADE,
    created_by_parent_id VARCHAR(36) REFERENCES app_parent (id) ON DELETE SET NULL,
    code                 VARCHAR(16) NOT NULL,
    expires_at           TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_app_household_invite_family UNIQUE (family_id),
    CONSTRAINT uq_app_household_invite_code UNIQUE (code)
);

-- New photos are files in a private directory, served only through signed URLs; media_id stays for photos
-- uploaded before (public media store).
ALTER TABLE workout_photo ADD COLUMN file_name VARCHAR(64);
ALTER TABLE workout_photo ALTER COLUMN media_id DROP NOT NULL;
ALTER TABLE workout_photo ADD CONSTRAINT ck_workout_photo_file CHECK (media_id IS NOT NULL OR file_name IS NOT NULL);
