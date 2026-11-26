-- Auditable order deletion (V119).
--
-- An ADMIN may delete a POS (store) order even after it was approved and completed.
-- The order row is still only soft-deleted (orders.active = 0, V80), so it keeps
-- every child row and shows on the Deleted orders page. What this migration adds is
-- the durable audit trail that makes that safe:
--
--   order_deletions          one immutable row per delete (who, when, why, status at
--                            the time, and a full JSON snapshot of the order). A
--                            restore fills the restored_* columns on the SAME row, so
--                            an order that is deleted, restored and deleted again has
--                            one row per deletion.
--   order_deletion_vouchers  the accounting link: each posted voucher the delete
--                            reversed, its reversal, and (after a restore) the voucher
--                            that replaced it. Posted vouchers are never edited; the
--                            same pattern as V117.
--
-- Additive only; existing data is untouched. Orders deleted before this release have
-- no row here and are shown as "deleted before audit tracking".

CREATE TABLE order_deletions (
    id                 BIGINT        NOT NULL AUTO_INCREMENT,
    order_id           BIGINT        NOT NULL,
    order_code         VARCHAR(30)   NOT NULL,
    order_source       VARCHAR(20)   NOT NULL,
    order_status       VARCHAR(30)   NOT NULL,
    reason             VARCHAR(500)  NOT NULL,
    deleted_by_id      BIGINT        NULL,
    deleted_by_name    VARCHAR(100)  NULL,
    deleted_at         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    ledger_reversed    BOOLEAN       NOT NULL DEFAULT FALSE,
    stock_returned     BOOLEAN       NOT NULL DEFAULT FALSE,
    snapshot           LONGTEXT      NOT NULL,
    restored_at        DATETIME      NULL,
    restored_by_id     BIGINT        NULL,
    restored_by_name   VARCHAR(100)  NULL,
    restore_reason     VARCHAR(500)  NULL,
    CONSTRAINT pk_order_deletions PRIMARY KEY (id),
    CONSTRAINT fk_order_deletions_order FOREIGN KEY (order_id) REFERENCES orders (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX ix_order_deletions_order ON order_deletions (order_id, id);
CREATE INDEX ix_order_deletions_deleted_at ON order_deletions (deleted_at, id);

CREATE TABLE order_deletion_vouchers (
    id                      BIGINT       NOT NULL AUTO_INCREMENT,
    deletion_id             BIGINT       NOT NULL,
    order_id                BIGINT       NOT NULL,
    ledger_source_type      VARCHAR(20)  NOT NULL,
    voucher_date            DATE         NOT NULL,
    original_voucher_id     BIGINT       NOT NULL,
    reversal_voucher_id     BIGINT       NULL,
    replacement_voucher_id  BIGINT       NULL,
    status                  VARCHAR(20)  NOT NULL DEFAULT 'REVERSED',
    CONSTRAINT pk_order_deletion_vouchers PRIMARY KEY (id),
    CONSTRAINT fk_order_deletion_vouchers_deletion
        FOREIGN KEY (deletion_id) REFERENCES order_deletions (id),
    CONSTRAINT fk_order_deletion_vouchers_original
        FOREIGN KEY (original_voucher_id) REFERENCES vouchers (id),
    CONSTRAINT fk_order_deletion_vouchers_reversal
        FOREIGN KEY (reversal_voucher_id) REFERENCES vouchers (id),
    CONSTRAINT fk_order_deletion_vouchers_replacement
        FOREIGN KEY (replacement_voucher_id) REFERENCES vouchers (id),
    CONSTRAINT uq_order_deletion_vouchers_source
        UNIQUE (deletion_id, ledger_source_type, original_voucher_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX ix_order_deletion_vouchers_order
    ON order_deletion_vouchers (order_id, ledger_source_type, id);
