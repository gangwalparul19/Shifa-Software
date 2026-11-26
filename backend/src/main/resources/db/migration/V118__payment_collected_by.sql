-- POS Receptionist: record WHO collected a payment.
--
-- A POS (store-pickup) order can be rung up with only part of the amount paid. The POS
-- receptionist then collects the balance at the counter, one or more times, and each
-- collection is its own row in `payments` (the table already allows many rows per order).
-- These two nullable columns say who took the money. They stay NULL on every row captured
-- at order entry, so existing data and every existing reader are unaffected.
--
-- `collected_by_name` is a snapshot, like the bank-account snapshots on the same table, so a
-- later rename or deactivation of the user does not change the historical record.

ALTER TABLE payments
    ADD COLUMN collected_by_id   BIGINT       NULL AFTER utr_normalized,
    ADD COLUMN collected_by_name VARCHAR(100) NULL AFTER collected_by_id;

-- "What did this receptionist collect today?" and the admin's day-end view.
CREATE INDEX ix_payments_collected_by_captured
    ON payments (collected_by_id, captured_at);
