-- V39: Hopík v2 profiles (docs/app-v2.md §2). Whoever moves is a profile of the household (app_family):
-- one adult profile per signed-in parent, kindergarten and school profiles for children. Points, challenge
-- progress, redemptions and crew membership move from the family to a profile.
--
-- v1 data (pilot, testers): every app_child becomes a profile with the same id (KINDERGARTEN/SCHOOL by the
-- kind of its school, KINDERGARTEN without one). A family's points, progress, redemptions and crew
-- memberships go to its oldest child profile. A family that has such data but no child gets an adult
-- profile for its oldest parent (decided in V39, docs/app-v2.md §2), so nothing is lost.

CREATE TABLE app_profile (
    id          VARCHAR(36) PRIMARY KEY,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    family_id   VARCHAR(36) NOT NULL REFERENCES app_family (id),
    parent_id   VARCHAR(36) UNIQUE REFERENCES app_parent (id), -- adult only: whose profile it is
    kind        VARCHAR(16) NOT NULL,                           -- ADULT | KINDERGARTEN | SCHOOL
    nickname    VARCHAR(24) NOT NULL,
    avatar      VARCHAR(64) NOT NULL,
    school_id   VARCHAR(36) REFERENCES school (id),             -- kindergarten / primary school, else null
    xp          INTEGER     NOT NULL DEFAULT 0,
    level       INTEGER     NOT NULL DEFAULT 1,
    archived_at TIMESTAMPTZ,
    CONSTRAINT ck_app_profile_adult CHECK ((kind = 'ADULT') = (parent_id IS NOT NULL))
);
CREATE INDEX idx_app_profile_family ON app_profile (family_id, created_at);
CREATE INDEX idx_app_profile_school ON app_profile (school_id);

INSERT INTO app_profile (id, created_at, updated_at, family_id, kind, nickname, avatar, school_id)
SELECT c.id, c.created_at, c.updated_at, c.family_id,
       CASE WHEN s.kind = 'PRIMARY' THEN 'SCHOOL' ELSE 'KINDERGARTEN' END,
       c.nickname, c.avatar, c.school_id
  FROM app_child c
  LEFT JOIN school s ON s.id = c.school_id;

INSERT INTO app_profile (id, created_at, updated_at, family_id, parent_id, kind, nickname, avatar)
SELECT gen_random_uuid()::text, now(), now(), f.id,
       (SELECT p.id FROM app_parent p WHERE p.family_id = f.id ORDER BY p.created_at, p.id LIMIT 1),
       'ADULT', left(coalesce(nullif(trim(f.public_nickname), ''), 'Já'), 24), 'hopik'
  FROM app_family f
 WHERE NOT EXISTS (SELECT 1 FROM app_profile x WHERE x.family_id = f.id)
   AND EXISTS (SELECT 1 FROM app_parent p WHERE p.family_id = f.id)
   AND (EXISTS (SELECT 1 FROM points_ledger e WHERE e.family_id = f.id)
     OR EXISTS (SELECT 1 FROM challenge_progress cp WHERE cp.family_id = f.id)
     OR EXISTS (SELECT 1 FROM redemption r WHERE r.family_id = f.id)
     OR EXISTS (SELECT 1 FROM app_crew_member m WHERE m.family_id = f.id));

-- The profile v1 data of a family goes to: oldest child, else the adult created above.
CREATE TEMP TABLE v39_main_profile ON COMMIT DROP AS
SELECT DISTINCT ON (family_id) family_id, id AS profile_id
  FROM app_profile
 ORDER BY family_id, (kind = 'ADULT'), created_at, id;

-- points_ledger: family → profile (deleting a profile deletes its ledger).
ALTER TABLE points_ledger ADD COLUMN profile_id VARCHAR(36) REFERENCES app_profile (id) ON DELETE CASCADE;
UPDATE points_ledger e SET profile_id = m.profile_id FROM v39_main_profile m WHERE m.family_id = e.family_id;
DELETE FROM points_ledger WHERE profile_id IS NULL;
ALTER TABLE points_ledger ALTER COLUMN profile_id SET NOT NULL;
DROP INDEX uq_points_ledger_challenge;
DROP INDEX idx_points_ledger_family;
ALTER TABLE points_ledger DROP COLUMN family_id;
CREATE INDEX idx_points_ledger_profile ON points_ledger (profile_id, created_at);
-- A challenge pays out at most once per profile.
CREATE UNIQUE INDEX uq_points_ledger_challenge ON points_ledger (challenge_id, profile_id)
    WHERE reason = 'CHALLENGE_COMPLETED';

-- challenge_progress: family → profile.
ALTER TABLE challenge_progress ADD COLUMN profile_id VARCHAR(36) REFERENCES app_profile (id) ON DELETE CASCADE;
UPDATE challenge_progress cp SET profile_id = m.profile_id FROM v39_main_profile m WHERE m.family_id = cp.family_id;
DELETE FROM challenge_progress WHERE profile_id IS NULL;
ALTER TABLE challenge_progress ALTER COLUMN profile_id SET NOT NULL;
ALTER TABLE challenge_progress DROP CONSTRAINT uq_challenge_progress;
DROP INDEX idx_challenge_progress_family;
ALTER TABLE challenge_progress DROP COLUMN family_id;
ALTER TABLE challenge_progress ADD CONSTRAINT uq_challenge_progress UNIQUE (challenge_id, profile_id);
CREATE INDEX idx_challenge_progress_profile ON challenge_progress (profile_id);

-- redemption: keeps family_id (household, pickup, anonymisation) and gains the profile that paid.
-- A deleted profile leaves the redemption to the household (profile_id null).
ALTER TABLE redemption ADD COLUMN profile_id VARCHAR(36) REFERENCES app_profile (id) ON DELETE SET NULL;
UPDATE redemption r SET profile_id = m.profile_id FROM v39_main_profile m WHERE m.family_id = r.family_id;
CREATE INDEX idx_redemption_profile ON redemption (profile_id, created_at);

-- Crews: a member is a profile (up to 5 crews per profile, 30 profiles per crew), the owner too.
ALTER TABLE app_crew_member ADD COLUMN profile_id VARCHAR(36) REFERENCES app_profile (id) ON DELETE CASCADE;
UPDATE app_crew_member cm SET profile_id = m.profile_id FROM v39_main_profile m WHERE m.family_id = cm.family_id;
DELETE FROM app_crew_member WHERE profile_id IS NULL;
ALTER TABLE app_crew_member ALTER COLUMN profile_id SET NOT NULL;
ALTER TABLE app_crew_member DROP CONSTRAINT uq_app_crew_member;
DROP INDEX idx_app_crew_member_family;
ALTER TABLE app_crew_member DROP COLUMN family_id;
ALTER TABLE app_crew_member ADD CONSTRAINT uq_app_crew_member UNIQUE (crew_id, profile_id);
CREATE INDEX idx_app_crew_member_profile ON app_crew_member (profile_id, created_at);

ALTER TABLE app_crew ADD COLUMN owner_profile_id VARCHAR(36) REFERENCES app_profile (id);
UPDATE app_crew c SET owner_profile_id = m.profile_id FROM v39_main_profile m WHERE m.family_id = c.owner_family_id;
-- An owner without data mapping (cannot happen in practice): the longest-standing member takes over.
UPDATE app_crew c SET owner_profile_id = (SELECT cm.profile_id FROM app_crew_member cm WHERE cm.crew_id = c.id
                                          ORDER BY cm.created_at, cm.id LIMIT 1)
 WHERE owner_profile_id IS NULL;
DELETE FROM app_crew WHERE owner_profile_id IS NULL;
ALTER TABLE app_crew ALTER COLUMN owner_profile_id SET NOT NULL;
ALTER TABLE app_crew DROP COLUMN owner_family_id;

-- daily_activity: still per household and day, but carries whose phone sent it; v1 steps/distance
-- challenges count it for that parent's adult profile. Unique per parent and day (decided in V39:
-- two parents' phones must not overwrite each other). Rows of a deleted parent go with them.
ALTER TABLE daily_activity ADD COLUMN parent_id VARCHAR(36) REFERENCES app_parent (id) ON DELETE CASCADE;
UPDATE daily_activity d SET parent_id = (SELECT p.id FROM app_parent p WHERE p.family_id = d.family_id
                                          ORDER BY p.created_at, p.id LIMIT 1);
DELETE FROM daily_activity WHERE parent_id IS NULL;
ALTER TABLE daily_activity ALTER COLUMN parent_id SET NOT NULL;
ALTER TABLE daily_activity DROP CONSTRAINT uq_daily_activity;
ALTER TABLE daily_activity ADD CONSTRAINT uq_daily_activity UNIQUE (parent_id, date);
CREATE INDEX idx_daily_activity_family ON daily_activity (family_id, date);

DROP TABLE app_child;
