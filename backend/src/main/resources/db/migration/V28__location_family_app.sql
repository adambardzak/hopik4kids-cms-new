-- V28: family mobile app (docs/family-app.md §3) — kindergartens offered in the app.
-- Only locations flagged in_family_app are listed in the app; city is shown next to the name.
ALTER TABLE location ADD COLUMN in_family_app BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE location ADD COLUMN city          VARCHAR(255);
