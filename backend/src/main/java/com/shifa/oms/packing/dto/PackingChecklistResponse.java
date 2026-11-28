package com.shifa.oms.packing.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * The printable packing checklist: one row per order that has not yet been handed to the
 * delivery partner, with the customer, what to pack, and (on paper) two sign-off columns.
 *
 * <p>An order drops off this list the moment it is handed over, so a sheet printed tomorrow only
 * carries what is still outstanding.
 *
 * @param periodLabel what the sheet was filtered by, as a person reads it ("All pending",
 *                    "Yesterday", "2026-11-20 to 2026-11-25")
 * @param from        first punched day included, or {@code null} when no start limit was applied
 * @param to          last punched day included, or {@code null} when no end limit was applied
 * @param orderCount  number of rows
 * @param totalUnits  total quantity to pack across every row
 * @param rows        oldest punched order first, so the longest-waiting parcels are at the top
 */
public record PackingChecklistResponse(
        String periodLabel,
        LocalDate from,
        LocalDate to,
        int orderCount,
        int totalUnits,
        List<Row> rows
) {

    /**
     * One order on the checklist. The customer's mobile number is deliberately not included: the
     * sheet is printed and passed around the packing floor, and the packer does not need it.
     *
     * @param stage    {@code TO_PACK} (still to be packed) or {@code PACKED} (packed, waiting to be
     *                 handed over), so a blank "Pack by" box on paper is not misread
     * @param location the delivery city, or the country for an order shipped outside India
     * @param note     the order / packaging note, or {@code null}
     */
    public record Row(
            Long orderId,
            String orderCode,
            LocalDateTime createdAt,
            String customerName,
            String location,
            String stage,
            String note,
            List<Item> items
    ) {
    }

    /** One product line to pack. */
    public record Item(String productName, int quantity) {
    }
}
