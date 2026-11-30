package com.shifa.oms.shippingfailure.dto;

import com.shifa.oms.common.PageResponse;
import com.shifa.oms.order.OrderSource;
import com.shifa.oms.statemachine.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * The admin "Shipping failures" work list: QuikShip courier orders whose shipment could not be booked
 * and that can still be moved to in-house (Ishika Enterprise) delivery.
 *
 * @param period      the period name that was applied (OVERALL means every open failure)
 * @param periodLabel what the period is called on screen
 * @param from        first day included (IST), or null when there is no start limit
 * @param to          last day included (IST), or null when there is no end limit
 * @param totalOpen   every open failure, whenever it happened (so an old one cannot hide behind a
 *                    short period)
 * @param failures    one page of the failures in the period, most recent first
 */
public record ShippingFailuresResponse(
        String period,
        String periodLabel,
        LocalDate from,
        LocalDate to,
        long totalOpen,
        PageResponse<Row> failures) {

    /**
     * One failed order.
     *
     * @param stage         IN_PACKING (still in the warehouse) or HANDED_OVER (given to delivery, no
     *                      tracking id): where the order is, so the admin knows how urgent it is
     * @param codAmount     what is still to collect on delivery
     * @param failureReason why QuikShip could not book it
     * @param failedAt      when it was first flagged (an upper bound for failures from before V122)
     */
    public record Row(
            Long orderId,
            String orderCode,
            LocalDateTime createdAt,
            LocalDateTime failedAt,
            String customerName,
            String customerMobile,
            String city,
            String state,
            String postalCode,
            BigDecimal totalAmount,
            BigDecimal codAmount,
            OrderStatus orderStatus,
            String stage,
            OrderSource source,
            String salespersonName,
            String failureReason) {
    }
}
