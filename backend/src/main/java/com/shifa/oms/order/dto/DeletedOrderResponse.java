package com.shifa.oms.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One row of the admin "Deleted orders" page: the order as it was, plus who deleted it, when and
 * why. An order deleted before deletions were recorded has {@code audited = false} and no
 * deletion details.
 *
 * @param audited whether a deletion record exists (false for orders deleted before V119)
 */
public record DeletedOrderResponse(
        Long id,
        String orderCode,
        String source,
        String orderStatus,
        String paymentStatus,
        String customerName,
        String customerMobile,
        BigDecimal totalAmount,
        BigDecimal amountReceived,
        LocalDateTime createdAt,
        String salespersonName,
        Long deletionId,
        LocalDateTime deletedAt,
        String deletedBy,
        String reason,
        boolean ledgerReversed,
        boolean stockReturned,
        boolean audited
) {
}
