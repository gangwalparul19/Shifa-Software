package com.shifa.oms.order.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Everything the "Deleted orders" detail view shows for one deleted order: the summary row, the
 * snapshot of the order as it was when deleted, and the full delete / restore history.
 *
 * @param snapshot the JSON snapshot of the deletion currently in force; null for an order deleted
 *                 before deletions were recorded
 * @param history  every deletion of this order, newest first
 */
public record DeletedOrderDetailResponse(
        DeletedOrderResponse order,
        JsonNode snapshot,
        List<DeletionEvent> history
) {

    /** One deletion, and the restore that undid it if there was one. */
    public record DeletionEvent(
            Long deletionId,
            String orderStatus,
            LocalDateTime deletedAt,
            String deletedBy,
            String reason,
            boolean ledgerReversed,
            boolean stockReturned,
            LocalDateTime restoredAt,
            String restoredBy,
            String restoreReason,
            List<VoucherEffect> vouchers
    ) {
    }

    /** An accounting entry the deletion reversed, and the entry that replaced it on restore. */
    public record VoucherEffect(
            String source,
            java.time.LocalDate voucherDate,
            String voucher,
            String reversal,
            String replacement
    ) {
    }
}
