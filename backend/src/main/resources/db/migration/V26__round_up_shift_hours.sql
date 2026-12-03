-- V26: hours from confirmed shifts are now rounded up to whole hours (45 min -> 1 h) for payroll.
-- Fix the rows created before that rule, but never touch a month whose report is already approved.
UPDATE work_log w
SET hours = CEIL(w.hours)
WHERE w.source = 'SHIFT'
  AND w.hours <> CEIL(w.hours)
  AND NOT EXISTS (
      SELECT 1 FROM work_report r
      WHERE r.user_id = w.trainer_id
        AND r.period = TO_CHAR(w.work_date, 'YYYY-MM')
        AND r.status = 'APPROVED'
  );
