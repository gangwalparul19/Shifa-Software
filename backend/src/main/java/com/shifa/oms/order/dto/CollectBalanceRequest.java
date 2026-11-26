package com.shifa.oms.order.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/**
 * A balance collected at the POS counter by the POS receptionist
 * ({@code POST /api/counter/orders/{id}/collect}).
 *
 * <p>The payment fields mirror order entry exactly: the amount, a payment method from the
 * admin-managed list (Cash included), the receiving bank/QR account (required for every method
 * except Cash), an optional UTR/reference and the payment screenshot. A screenshot is required
 * for every collection, Cash included.
 */
public record CollectBalanceRequest(
        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", message = "amount must be greater than zero")
        @Digits(integer = 10, fraction = 2, message = "amount must be a DECIMAL(12,2) value")
        BigDecimal amount,

        @Size(max = 30, message = "paymentMethod must be at most 30 characters")
        String paymentMethod,

        Long paymentAccountId,

        @Size(max = 80, message = "paymentUtr must be at most 80 characters")
        String paymentUtr,

        // Primary proof (uploaded through POST /api/counter/payment-screenshots).
        @Size(max = 512, message = "paymentScreenshotKey must be at most 512 characters")
        String paymentScreenshotKey,

        @Size(max = 10, message = "at most 10 payment screenshots are allowed")
        List<@Size(max = 512) String> paymentScreenshotKeys
) {
}
