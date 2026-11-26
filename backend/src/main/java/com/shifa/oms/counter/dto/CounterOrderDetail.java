package com.shifa.oms.counter.dto;

import com.shifa.oms.order.dto.OrderPaymentResponse;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/** Everything the receptionist needs to take a payment for one POS order. */
public record CounterOrderDetail(
        Long id,
        String orderCode,
        String orderStatus,
        /** True once the sale is complete and the customer can take the goods. */
        boolean completed,
        String customerName,
        String customerMobile,
        String notes,
        BigDecimal subtotal,
        BigDecimal discountAmount,
        BigDecimal totalAmount,
        BigDecimal amountReceived,
        BigDecimal balanceDue,
        String paymentStatus,
        String verificationStatus,
        LocalDateTime createdAt,
        String salespersonName,
        List<Line> items,
        /** Every payment on the order, oldest first; counter collections carry the collector's name. */
        List<OrderPaymentResponse> payments) {

    /** One purchased line. */
    public record Line(String productName, int quantity, BigDecimal rate, BigDecimal lineTotal) {
    }
}
