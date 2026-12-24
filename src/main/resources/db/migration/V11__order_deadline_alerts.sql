ALTER TABLE order_record
  ADD COLUMN late_alerted_for DATE NULL,
  ADD COLUMN at_risk_alerted_for DATE NULL;

ALTER TABLE notification
  ADD COLUMN due_date DATE NULL;

UPDATE order_record
SET late_alerted_for = planned_ending_date
WHERE deleted = 0 AND planned_ending_date < CURRENT_DATE;
