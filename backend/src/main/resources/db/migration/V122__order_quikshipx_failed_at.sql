-- V122 — remember WHEN a QuikShip shipment failed (2026-11-28). Additive only.
--
-- orders.quikshipx_failure_reason (V75) says THAT a shipment failed and why, but nothing said when, so the
-- "Stuck shipments" figure on the dashboard could only ever show every failure that has ever been recorded
-- and could not follow the dashboard's Today / Yesterday / date-range selector. This column holds the time
-- the order was first flagged. It is set when a failure is first recorded and cleared together with the
-- reason, so it always describes the CURRENT failure.
--
-- Existing failures are filled in from orders.updated_at, which MySQL moved to "now" when the failure
-- reason was written and has only moved since if the order changed again (for example when it was handed
-- over). So for orders that failed before this migration the date is the last time the order changed, an
-- upper bound on the real failure time, never earlier than it. `updated_at = updated_at` is written out so
-- this statement does not stamp every affected row with the migration time.

ALTER TABLE orders
    ADD COLUMN quikshipx_failed_at DATETIME NULL AFTER quikshipx_failure_reason;

UPDATE orders
   SET quikshipx_failed_at = updated_at,
       updated_at = updated_at
 WHERE quikshipx_failure_reason IS NOT NULL
   AND quikshipx_failed_at IS NULL;

CREATE INDEX ix_orders_qsx_failed_at ON orders (quikshipx_failed_at);
