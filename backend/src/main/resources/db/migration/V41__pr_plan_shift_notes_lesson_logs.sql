-- V41: PR notes on shifts, PR weekly plan, lesson logs + individual child notes.

-- A note from PR to the trainers of one lesson occurrence. slot_key = program id or "override:<id>"
-- (same key as shift_signup.program_id), so one-off events work too.
CREATE TABLE shift_note (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    slot_key    VARCHAR(80)  NOT NULL,
    lesson_date DATE         NOT NULL,
    author_id   VARCHAR(36)  NOT NULL REFERENCES app_user (id) ON DELETE CASCADE,
    text        TEXT         NOT NULL
);
CREATE INDEX idx_shift_note_slot ON shift_note (slot_key, lesson_date);
CREATE INDEX idx_shift_note_date ON shift_note (lesson_date);

-- Free-form weekly plan of the PR managers (one card = one thing planned on one day).
CREATE TABLE pr_plan_item (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    plan_date   DATE         NOT NULL,
    title       VARCHAR(200) NOT NULL,
    note        TEXT,
    color       VARCHAR(20)  NOT NULL DEFAULT 'blue',
    done        BOOLEAN      NOT NULL DEFAULT FALSE,
    author_id   VARCHAR(36)  REFERENCES app_user (id) ON DELETE SET NULL
);
CREATE INDEX idx_pr_plan_date ON pr_plan_item (plan_date);

-- Trainer's record of one held lesson (program + date).
CREATE TABLE lesson_log (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    program_id  VARCHAR(36)  NOT NULL REFERENCES program (id),
    lesson_date DATE         NOT NULL,
    topic       VARCHAR(200),
    summary     TEXT,
    worked      TEXT,
    not_worked  TEXT,
    author_id   VARCHAR(36)  REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT uq_lesson_log UNIQUE (program_id, lesson_date)
);

-- Observations about a child (kind NOTE) and a praise star for a lesson (kind STAR).
CREATE TABLE child_note (
    id          VARCHAR(36)  PRIMARY KEY,
    created_at  TIMESTAMPTZ  NOT NULL,
    updated_at  TIMESTAMPTZ  NOT NULL,
    child_id    VARCHAR(36)  NOT NULL REFERENCES child (id) ON DELETE CASCADE,
    program_id  VARCHAR(36)  REFERENCES program (id),
    lesson_date DATE,
    kind        VARCHAR(10)  NOT NULL,
    category    VARCHAR(20),
    text        TEXT,
    author_id   VARCHAR(36)  REFERENCES app_user (id) ON DELETE SET NULL
);
CREATE INDEX idx_child_note_child ON child_note (child_id, created_at DESC);
CREATE INDEX idx_child_note_lesson ON child_note (program_id, lesson_date);
CREATE UNIQUE INDEX uq_child_note_star ON child_note (child_id, program_id, lesson_date) WHERE kind = 'STAR';
