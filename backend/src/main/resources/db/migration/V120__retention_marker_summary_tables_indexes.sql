-- V120 — platform review follow-up (2026-11-28). Additive only.
--
-- 1. orders.audit_purged_at: the retention job stamps an order once the detailed audit trail of a
--    delivered order has been cleaned up (3 days after delivery by default), so it never looks at
--    the same order twice. Not mapped by the JPA entity on purpose: only the job reads or writes it.
-- 2. Two indexes the platform review found missing:
--      * outbox (aggregate_type, aggregate_id, event_type): payment verify/correct, the delete guard
--        and the QuikShipX retry all look events up by order; without it each lookup scanned every
--        row of that event type.
--      * orders (delivery_method, quikshipx_failure_reason): the owner dashboard and the Exception
--        Center count orders with a QuikShipX failure on every load.
-- 3. The nightly sales summary tables. They hold one row per day x source x salesperson x delivery
--    method x order status (and one per product for the product table), rebuilt in full each night
--    from the orders table. created_by = 0 means "no salesperson" (Shopify and other imports).
--    Readers use these tables for days before yesterday and read yesterday and today live.

ALTER TABLE orders
    ADD COLUMN audit_purged_at DATETIME NULL;

CREATE INDEX ix_orders_audit_purge ON orders (audit_purged_at, order_status);

CREATE INDEX ix_outbox_aggregate ON outbox (aggregate_type, aggregate_id, event_type);

CREATE INDEX ix_orders_qsx_failure ON orders (delivery_method, quikshipx_failure_reason(10));

CREATE TABLE daily_sales_summary (
    summary_date         DATE          NOT NULL,
    source               VARCHAR(20)   NOT NULL,
    created_by           BIGINT        NOT NULL DEFAULT 0,
    delivery_method      VARCHAR(20)   NOT NULL,
    order_status         VARCHAR(30)   NOT NULL,
    order_count          INT           NOT NULL,
    total_amount         DECIMAL(16,2) NOT NULL,
    discount_amount      DECIMAL(16,2) NOT NULL,
    cod_amount           DECIMAL(16,2) NOT NULL,
    amount_received      DECIMAL(16,2) NOT NULL,
    customer_outstanding DECIMAL(16,2) NOT NULL,
    CONSTRAINT pk_daily_sales_summary
        PRIMARY KEY (summary_date, source, created_by, delivery_method, order_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX ix_daily_sales_summary_person ON daily_sales_summary (created_by, summary_date);

CREATE TABLE daily_product_summary (
    summary_date  DATE          NOT NULL,
    source        VARCHAR(20)   NOT NULL,
    created_by    BIGINT        NOT NULL DEFAULT 0,
    product_id    BIGINT        NOT NULL DEFAULT 0,
    product_name  VARCHAR(200)  NOT NULL,
    order_status  VARCHAR(30)   NOT NULL,
    quantity      BIGINT        NOT NULL,
    line_total    DECIMAL(16,2) NOT NULL,
    order_count   INT           NOT NULL,
    CONSTRAINT pk_daily_product_summary
        PRIMARY KEY (summary_date, source, created_by, product_id, product_name, order_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX ix_daily_product_summary_product ON daily_product_summary (product_id, summary_date);
