package com.shifa.oms.counter.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * One balance collected at the counter. Also the JPQL constructor-expression target of
 * {@code CounterQueryRepository}, so the component order must match that query.
 */
public record CounterCollectionRow(
        Long orderId,
        String orderCode,
        String customerName,
        Long paymentId,
        BigDecimal amount,
        String paymentMethod,
        String accountName,
        String collectedByName,
        LocalDateTime collectedAt) {
}
