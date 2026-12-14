-- V36: short pickup code for physical rewards (typed in when the QR can't be scanned).
-- Stored like the QR token: SHA-256 of the normalised code for lookup, AES-GCM encrypted for the app.
ALTER TABLE redemption ADD COLUMN pickup_code      TEXT;
ALTER TABLE redemption ADD COLUMN pickup_code_hash VARCHAR(64);
-- Unique among pending pickups (codes may repeat once a pickup is closed).
CREATE UNIQUE INDEX uq_redemption_pending_code ON redemption (pickup_code_hash)
    WHERE status = 'PENDING_PICKUP';
