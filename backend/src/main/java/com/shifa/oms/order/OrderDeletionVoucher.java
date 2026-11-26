package com.shifa.oms.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

/**
 * Accounting link for one deleted order (V119): a posted voucher that the delete reversed, the
 * reversal voucher, and, after a restore, the voucher that replaced it.
 *
 * <p>Posted vouchers are immutable, so a delete never edits them. It posts an exact negation on
 * the voucher's own date (keeping the books in step with the order-based GST and P&amp;L reports,
 * which stop counting the order), and a restore posts the original lines again.
 */
@Entity
@Table(name = "order_deletion_vouchers")
public class OrderDeletionVoucher {

    public static final String STATUS_REVERSED = "REVERSED";
    public static final String STATUS_RESTORED = "RESTORED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "deletion_id", nullable = false)
    private Long deletionId;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    /** The ledger source the voucher was posted for: ORDER, PAYMENT or ORDER_DELIVERY. */
    @Column(name = "ledger_source_type", nullable = false, length = 20)
    private String ledgerSourceType;

    @Column(name = "voucher_date", nullable = false)
    private LocalDate voucherDate;

    /** The voucher that was live when the order was deleted (the one that got reversed). */
    @Column(name = "original_voucher_id", nullable = false)
    private Long originalVoucherId;

    @Column(name = "reversal_voucher_id")
    private Long reversalVoucherId;

    @Column(name = "replacement_voucher_id")
    private Long replacementVoucherId;

    @Column(name = "status", nullable = false, length = 20)
    private String status = STATUS_REVERSED;

    protected OrderDeletionVoucher() {
        // Required by JPA.
    }

    public OrderDeletionVoucher(Long deletionId, Long orderId, String ledgerSourceType,
                                LocalDate voucherDate, Long originalVoucherId) {
        this.deletionId = deletionId;
        this.orderId = orderId;
        this.ledgerSourceType = ledgerSourceType;
        this.voucherDate = voucherDate;
        this.originalVoucherId = originalVoucherId;
    }

    public void markReversed(Long reversalVoucherId) {
        this.reversalVoucherId = reversalVoucherId;
        this.status = STATUS_REVERSED;
    }

    public void markRestored(Long replacementVoucherId) {
        this.replacementVoucherId = replacementVoucherId;
        this.status = STATUS_RESTORED;
    }

    public Long getId() { return id; }
    public Long getDeletionId() { return deletionId; }
    public Long getOrderId() { return orderId; }
    public String getLedgerSourceType() { return ledgerSourceType; }
    public LocalDate getVoucherDate() { return voucherDate; }
    public Long getOriginalVoucherId() { return originalVoucherId; }
    public Long getReversalVoucherId() { return reversalVoucherId; }
    public Long getReplacementVoucherId() { return replacementVoucherId; }
    public String getStatus() { return status; }
}
