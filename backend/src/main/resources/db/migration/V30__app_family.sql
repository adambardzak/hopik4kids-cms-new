-- V30: family app accounts (docs/family-app.md §3). Kept separate from registrations' parent/child:
-- different purpose of processing (GDPR) — the app stores only an e-mail and children's nicknames.

CREATE TABLE app_family (
    id                 VARCHAR(36) PRIMARY KEY,
    created_at         TIMESTAMPTZ NOT NULL,
    updated_at         TIMESTAMPTZ NOT NULL,
    leaderboard_opt_in BOOLEAN     NOT NULL DEFAULT false,
    public_nickname    VARCHAR(40)
);

CREATE TABLE app_parent (
    id           VARCHAR(36)  PRIMARY KEY,
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    family_id    VARCHAR(36)  NOT NULL REFERENCES app_family (id),
    email        VARCHAR(255) NOT NULL UNIQUE, -- always lower-case
    last_seen_at TIMESTAMPTZ
);
CREATE INDEX idx_app_parent_family ON app_parent (family_id);

-- No name, birth date or personal id — nickname, avatar and class only.
CREATE TABLE app_child (
    id         VARCHAR(36) PRIMARY KEY,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    family_id  VARCHAR(36) NOT NULL REFERENCES app_family (id),
    nickname   VARCHAR(24) NOT NULL,
    avatar     VARCHAR(64) NOT NULL,
    class_id   VARCHAR(36) NOT NULL REFERENCES kindergarten_class (id)
);
CREATE INDEX idx_app_child_family ON app_child (family_id);
CREATE INDEX idx_app_child_class ON app_child (class_id);
