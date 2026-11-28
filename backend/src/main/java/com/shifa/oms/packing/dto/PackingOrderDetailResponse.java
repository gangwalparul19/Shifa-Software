package com.shifa.oms.packing.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * A READ-ONLY view of one order for the packing team, shown when a packer opens an order from their
 * own queue.
 *
 * <p>It carries what is needed to pack, label and hand over a parcel (who and where it goes, what is
 * in it, any packaging note, the courier tracking id, who it was handed to) and the amount to collect on
 * delivery. It deliberately leaves out prices, discounts, payment proofs, payment status details,
 * receivable and ledger data and the customer's e-mail: a packer has no use for them, and the general
 * order endpoints stay closed to the role.
 */
public record PackingOrderDetailResponse(
        Long id,
        String orderCode,
        String orderStatus,
        LocalDateTime createdAt,
        String salespersonName,
        String customerName,
        String customerMobile,
        String alternateMobile,
        String addressLine,
        String city,
        String state,
        String postalCode,
        String country,
        List<Item> items,
        int totalUnits,
        String notes,
        String deliveryMethod,
        boolean courierOrder,
        String awb,
        String courierName,
        int packageCount,
        String handoverName,
        String handoverPhone,
        String vehicleNumber,
        BigDecimal codAmount) {

    /** One product line: name and quantity only. */
    public record Item(String productName, int quantity) {
    }
}
