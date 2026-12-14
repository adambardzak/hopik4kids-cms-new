-- V35: push notifications (docs/family-app.md §7) — remember what was already announced/reminded,
-- so the morning and reminder jobs are idempotent.
ALTER TABLE challenge  ADD COLUMN announced_at     TIMESTAMPTZ;
ALTER TABLE redemption ADD COLUMN reminder_sent_at TIMESTAMPTZ;
