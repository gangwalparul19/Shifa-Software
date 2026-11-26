package com.shifa.oms.counter.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * What was collected at the counter today (India time): the receptionist's own collections, or
 * everyone's when an admin asks. The day-end tally for the cash drawer and the bank accounts.
 */
public record CounterTodayResponse(
        LocalDate date,
        /** {@code ME} for a receptionist, {@code ALL} for an admin. */
        String scope,
        BigDecimal totalCollected,
        int collectionCount,
        List<MethodTotal> byMethod,
        List<CounterCollectionRow> collections) {

    /** The total collected with one payment method. */
    public record MethodTotal(String method, BigDecimal amount, int count) {
    }
}
