package com.shifa.oms.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

/**
 * Durable audit record of one ADMIN deletion of an order (V119).
 *
 * <p>The order itself is only soft-deleted ({@code orders.active = false}); this row is the
 * evidence of who deleted it, when, why, what the order looked like at that moment (a JSON
 * snapshot), and what the delete did to the books and the stock. It is written in the same
 * transaction as the delete, so a delete can never happen without its record (unlike
 * {@code AuditService.record}, which is best-effort and swallows failures).
 *
 * <p>A restore fills the {@code restored_*} columns on the same row, so deleting, restoring and
 * deleting an order again leaves one row per deletion.
 */
@Entity
@Table(name = "order_deletions")
public class OrderDeletion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "order_code", nullable = false, length = 30)
    private String orderCode;

    @Column(name = "order_source", nullable = false, length = 20)
    private String orderSource;

    @Column(name = "order_status", nullable = false, length = 30)
    private String orderStatus;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "deleted_by_id")
    private Long deletedById;

    @Column(name = "deleted_by_name", length = 100)
    private String deletedByName;

    @Column(name = "deleted_at", nullable = false)
    private LocalDateTime deletedAt;

    @Column(name = "ledger_reversed", nullable = false)
    private boolean ledgerReversed;

    @Column(name = "stock_returned", nullable = false)
    private boolean stockReturned;

    @Column(name = "snapshot", columnDefinition = "LONGTEXT", nullable = false)
    private String snapshot;

    @Column(name = "restored_at")
    private LocalDateTime restoredAt;

    @Column(name = "restored_by_id")
    private Long restoredById;

    @Column(name = "restored_by_name", length = 100)
    private String restoredByName;

    @Column(name = "restore_reason", length = 500)
    private String restoreReason;

    protected OrderDeletion() {
        // Required by JPA.
    }

    public OrderDeletion(Long orderId, String orderCode, String orderSource, String orderStatus,
                         String reason, Long deletedById, String deletedByName,
                         LocalDateTime deletedAt, String snapshot) {
        this.orderId = orderId;
        this.orderCode = orderCode;
        this.orderSource = orderSource;
        this.orderStatus = orderStatus;
        this.reason = reason;
        this.deletedById = deletedById;
        this.deletedByName = deletedByName;
        this.deletedAt = deletedAt;
        this.snapshot = snapshot;
    }

    /** Records what the delete did, and replaces the snapshot with the final one. */
    public void recordEffects(boolean ledgerReversed, boolean stockReturned, String finalSnapshot) {
        this.ledgerReversed = ledgerReversed;
        this.stockReturned = stockReturned;
        this.snapshot = finalSnapshot;
    }

    public void markRestored(Long byId, String byName, String restoreReason, LocalDateTime at) {
        this.restoredById = byId;
        this.restoredByName = byName;
        this.restoreReason = restoreReason;
        this.restoredAt = at;
    }

    public boolean isRestored() {
        return restoredAt != null;
    }

    public Long getId() { return id; }
    public Long getOrderId() { return orderId; }
    public String getOrderCode() { return orderCode; }
    public String getOrderSource() { return orderSource; }
    public String getOrderStatus() { return orderStatus; }
    public String getReason() { return reason; }
    public Long getDeletedById() { return deletedById; }
    public String getDeletedByName() { return deletedByName; }
    public LocalDateTime getDeletedAt() { return deletedAt; }
    public boolean isLedgerReversed() { return ledgerReversed; }
    public boolean isStockReturned() { return stockReturned; }
    public String getSnapshot() { return snapshot; }
    public LocalDateTime getRestoredAt() { return restoredAt; }
    public Long getRestoredById() { return restoredById; }
    public String getRestoredByName() { return restoredByName; }
    public String getRestoreReason() { return restoreReason; }
}
