package com.shifa.oms.counter.dto;

import java.math.BigDecimal;
import java.util.List;

/** The counter list: orders with a balance to collect, and fully paid ones waiting for the payment check. */
public record CounterQueueResponse(
        /** POS orders with a balance due, newest first. */
        List<CounterOrderRow> awaitingBalance,
        /** Total balance still to be collected across {@code awaitingBalance}. */
        BigDecimal totalBalanceDue,
        /** POS orders paid in full whose earlier payment is still with the Payment Verifier. */
        List<CounterOrderRow> awaitingPaymentCheck) {
}
