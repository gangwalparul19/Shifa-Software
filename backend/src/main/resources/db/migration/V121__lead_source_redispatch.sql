-- V121 — add the REDISPATCH lead source (client request, 2026-11-28). Additive only.
--
-- The order and lead forms offer the values of the com.shifa.oms.order.LeadSource enum, and the
-- admin-managed availability list in lead_sources (CRM settings, seeded from the enum by V91)
-- must carry the same value or the CRM pickers would not list it. orders.lead_source and
-- leads.lead_source are already VARCHAR(40) (V82), so REDISPATCH fits without a column change.
--
-- Written so it can be re-run safely: the row is only added when no source of that name exists,
-- and an admin who has already created a "Redispatch" source by hand is left alone. The next sort
-- position is worked out in a derived table so the NOT EXISTS test alone decides whether a row is
-- inserted (an aggregate directly in this SELECT would return a row even when nothing matched).

INSERT INTO lead_sources (name, active, sort_order)
SELECT 'REDISPATCH', TRUE, next_position.value
FROM (SELECT COALESCE(MAX(sort_order), 0) + 1 AS value FROM lead_sources) AS next_position
WHERE NOT EXISTS (SELECT 1 FROM lead_sources WHERE UPPER(name) = 'REDISPATCH');
