package com.shifa.oms.counter.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One POS order in the receptionist's counter list. Carries only what the counter needs: who the
 * customer is, what they owe, and whether an earlier payment is still waiting for the Payment
 * Verifier. No order-level data beyond that is exposed to this role.
 */
public record CounterOrderRow(
        Long id,
        String orderCode,
        String customerName,
        String customerMobile,
        BigDecimal totalAmount,
        BigDecimal amountReceived,
        /** What the customer still has to pay. Zero for an order that is only waiting for a payment check. */
        BigDecimal balanceDue,
        String paymentStatus,
        /** PENDING, VERIFIED, REJECTED or null (nothing was paid at ring-up). */
        String verificationStatus,
        LocalDateTime createdAt,
        /** The salesperson who rang the sale up. */
        String salespersonName,
        /** Short "Product x2, Product x1" description of what was bought. */
        String itemsSummary,
        /** True when part of the balance has already been collected at the counter. */
        boolean partlyCollected) {
}
