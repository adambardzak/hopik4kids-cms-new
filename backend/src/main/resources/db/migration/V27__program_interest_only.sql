-- V27: program can be opened as "interest only": registrations get an acknowledgement mail, no invoice,
-- until an admin confirms the program opens.
ALTER TABLE program ADD COLUMN interest_only boolean NOT NULL DEFAULT false;
