package com.shifa.oms.order;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One order payment transaction, mapped to {@code payments}. Legacy rows may
 * have only amount/screenshot; new rows also preserve method, receiving-account
 * snapshot, and UTR for reconciliation.
 */
@Entity
@Table(name = "payments")
public class OrderPayment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "amount_received", nullable = false, precision = 12, scale = 2)
    private BigDecimal amountReceived = BigDecimal.ZERO;

    @Column(name = "screenshot_key", length = 512)
    private String screenshotKey;

    /**
     * Code of the {@code payment_methods} row the payment was collected with. Plain text on
     * purpose: methods are admin-managed, and a method that is later renamed or deactivated must
     * not make historical payments unreadable.
     */
    @Column(name = "payment_method", length = 30)
    private String paymentMethod;

    @Column(name = "bank_account_id")
    private Long bankAccountId;

    @Column(name = "bank_account_name_snapshot", length = 100)
    private String bankAccountNameSnapshot;

    @Column(name = "bank_account_masked_snapshot", length = 80)
    private String bankAccountMaskedSnapshot;

    @Column(name = "utr", length = 80)
    private String utr;

    /** Canonical UTR used by the database uniqueness boundary and matching queries. */
    @Column(name = "utr_normalized", length = 80)
    private String utrNormalized;

    @Column(name = "captured_at", insertable = false, updatable = false)
    private LocalDateTime capturedAt;

    /**
     * Who took this payment, for a balance collected at the POS counter (V118). Null on every
     * payment captured at order entry. The name is a snapshot so a later rename of the user does
     * not rewrite history.
     */
    @Column(name = "collected_by_id")
    private Long collectedById;

    @Column(name = "collected_by_name", length = 100)
    private String collectedByName;

    protected OrderPayment() {
        // Required by JPA.
    }

    public OrderPayment(BigDecimal amountReceived, String screenshotKey) {
        this(amountReceived, screenshotKey, null, null, null, null, null);
    }

    public OrderPayment(BigDecimal amountReceived, String screenshotKey,
                        String paymentMethod, Long bankAccountId,
                        String bankAccountNameSnapshot, String bankAccountMaskedSnapshot,
                        String utr) {
        this.amountReceived = amountReceived;
        this.screenshotKey = screenshotKey;
        this.paymentMethod = paymentMethod;
        this.bankAccountId = bankAccountId;
        this.bankAccountNameSnapshot = bankAccountNameSnapshot;
        this.bankAccountMaskedSnapshot = bankAccountMaskedSnapshot;
        this.utr = UtrNormalizer.normalize(utr);
        this.utrNormalized = this.utr;
    }

    public Long getId() { return id; }
    public BigDecimal getAmountReceived() { return amountReceived; }
    public String getScreenshotKey() { return screenshotKey; }
    public String getPaymentMethod() { return paymentMethod; }
    public Long getBankAccountId() { return bankAccountId; }
    public String getBankAccountNameSnapshot() { return bankAccountNameSnapshot; }
    public String getBankAccountMaskedSnapshot() { return bankAccountMaskedSnapshot; }
    public String getUtr() { return utr; }
    public String getUtrNormalized() { return utrNormalized; }
    public LocalDateTime getCapturedAt() { return capturedAt; }
    public Long getCollectedById() { return collectedById; }
    public String getCollectedByName() { return collectedByName; }

    /** True when this payment was taken at the POS counter after the order was rung up. */
    public boolean isCounterCollection() { return collectedById != null; }

    /**
     * Marks this payment as collected at the POS counter by the given user. Called once, on the
     * new row, before it is saved; never used to re-attribute an existing payment.
     */
    public OrderPayment collectedBy(Long userId, String displayName) {
        this.collectedById = userId;
        this.collectedByName = displayName == null || displayName.isBlank()
                ? null : displayName.trim();
        return this;
    }

    /** Replaces the current payment snapshot while preserving its proof and capture timestamp. */
    public void replaceCapture(BigDecimal amountReceived, String paymentMethod, Long bankAccountId,
                               String bankAccountNameSnapshot, String bankAccountMaskedSnapshot,
                               String utr) {
        this.amountReceived = amountReceived;
        this.paymentMethod = paymentMethod;
        this.bankAccountId = bankAccountId;
        this.bankAccountNameSnapshot = bankAccountNameSnapshot;
        this.bankAccountMaskedSnapshot = bankAccountMaskedSnapshot;
        this.utr = UtrNormalizer.normalize(utr);
        this.utrNormalized = this.utr;
    }

    /** Clears monetary metadata when an administrator corrects an order to zero upfront payment. */
    public void clearCapture() {
        replaceCapture(BigDecimal.ZERO, null, null, null, null, null);
    }
}
