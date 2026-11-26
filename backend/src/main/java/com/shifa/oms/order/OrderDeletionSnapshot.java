package com.shifa.oms.order;

import com.shifa.oms.ledger.Voucher;
import com.shifa.oms.statemachine.OrderStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the JSON snapshot stored on an {@link OrderDeletion}: the order exactly as it was when
 * an admin deleted it (customer, amounts, items, payments, proofs, status history), plus what
 * the delete did to the ledger and the stock.
 *
 * <p>The snapshot is plain maps and lists of strings and numbers so it serialises the same way
 * everywhere. Every timestamp is written with its IST offset ({@code +05:30}) so the screen shows
 * the right time whatever the viewer's device clock says. It is evidence, not live data: nothing
 * reads it back to rebuild an order.
 */
public final class OrderDeletionSnapshot {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private OrderDeletionSnapshot() {
    }

    /** The order as it stands before any delete effect is applied. */
    static Map<String, Object> of(OrderEntity order, String salespersonName) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("version", 1);

        Map<String, Object> head = new LinkedHashMap<>();
        head.put("id", order.getId());
        head.put("code", order.getOrderCode());
        head.put("source", order.getSource() == null ? null : order.getSource().name());
        head.put("status", order.getOrderStatus() == null ? null : order.getOrderStatus().name());
        head.put("paymentStatus", order.getPaymentStatus() == null ? null : order.getPaymentStatus().name());
        head.put("paymentVerification", order.getPaymentVerificationStatus() == null
                ? null : order.getPaymentVerificationStatus().name());
        head.put("invoiceNumber", order.getInvoiceNumber());
        head.put("deliveryMethod", order.getDeliveryMethod() == null ? null : order.getDeliveryMethod().name());
        head.put("leadSource", order.getLeadSource() == null ? null : order.getLeadSource().name());
        head.put("createdAt", ist(order.getCreatedAt()));
        head.put("createdById", order.getCreatedBy());
        head.put("createdByName", salespersonName);
        head.put("notes", order.getNotes());
        root.put("order", head);

        Map<String, Object> customer = new LinkedHashMap<>();
        customer.put("name", order.getCustomerName());
        customer.put("mobile", order.getCustomerMobile());
        customer.put("alternateMobile", order.getAlternateMobile());
        customer.put("email", order.getCustomerEmail());
        customer.put("address", order.getAddressLine());
        customer.put("city", order.getCity());
        customer.put("state", order.getState());
        customer.put("postalCode", order.getPostalCode());
        customer.put("country", order.getCountry());
        customer.put("gstin", order.getBuyerGstin());
        root.put("customer", customer);

        Map<String, Object> amounts = new LinkedHashMap<>();
        amounts.put("total", order.getTotalAmount());
        amounts.put("amountReceived", order.getAmountReceived());
        amounts.put("remaining", order.getRemainingAmount());
        amounts.put("cashOnDelivery", order.getCodAmount());
        amounts.put("customerOutstanding", order.getCustomerOutstanding());
        amounts.put("discountType", order.getDiscountType());
        amounts.put("discountValue", order.getDiscountValue());
        amounts.put("discountAmount", order.getDiscountAmount());
        root.put("amounts", amounts);

        List<Map<String, Object>> items = new ArrayList<>();
        for (OrderLineItem item : order.getLineItems()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("productId", item.getProductId());
            row.put("name", item.getProductName());
            row.put("hsn", item.getHsnCode());
            row.put("gstRate", item.getGstRate());
            row.put("quantity", item.getQuantity());
            row.put("rate", item.getRate());
            row.put("lineTotal", item.getLineTotal());
            items.add(row);
        }
        root.put("items", items);

        List<Map<String, Object>> payments = new ArrayList<>();
        for (OrderPayment payment : order.getPayments()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", payment.getId());
            row.put("amount", payment.getAmountReceived());
            row.put("method", payment.getPaymentMethod());
            row.put("account", payment.getBankAccountNameSnapshot());
            row.put("accountMasked", payment.getBankAccountMaskedSnapshot());
            row.put("utr", payment.getUtr());
            row.put("collectedBy", payment.getCollectedByName());
            row.put("capturedAt", ist(payment.getCapturedAt()));
            payments.add(row);
        }
        root.put("payments", payments);

        List<Map<String, Object>> proofs = new ArrayList<>();
        for (OrderPaymentScreenshot proof : order.getPaymentScreenshots()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("filename", proof.getFilename());
            row.put("storageKey", proof.getStorageKey());
            proofs.add(row);
        }
        root.put("proofs", proofs);

        List<Map<String, Object>> history = new ArrayList<>();
        for (OrderStatusHistory entry : order.getStatusHistory()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("from", entry.getFromStatus() == null ? null : entry.getFromStatus().name());
            row.put("to", entry.getToStatus() == null ? null : entry.getToStatus().name());
            row.put("at", ist(entry.getChangedAt()));
            row.put("actor", entry.getActor());
            row.put("source", entry.getSource());
            history.add(row);
        }
        root.put("history", history);

        root.put("ledger", List.of());
        root.put("stock", List.of());
        return root;
    }

    /** One entry of the {@code ledger} section: a voucher the delete reversed. */
    static Map<String, Object> ledgerEntry(String sourceType, LocalDate voucherDate,
                                           Voucher original, Voucher reversal) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("source", sourceType);
        row.put("voucherDate", voucherDate == null ? null : voucherDate.toString());
        row.put("voucher", original == null ? null : original.getVoucherReference());
        row.put("reversal", reversal == null ? null : reversal.getVoucherReference());
        return row;
    }

    /** One entry of the {@code stock} section: units of a tracked product returned to stock. */
    static Map<String, Object> stockEntry(Long productId, String name, int quantity) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("productId", productId);
        row.put("name", name);
        row.put("quantity", quantity);
        return row;
    }

    /** An IST timestamp with its offset ({@code 2026-11-26T10:15:30+05:30}), or null. */
    static String ist(LocalDateTime value) {
        return value == null ? null : value.atZone(IST).toOffsetDateTime().toString();
    }

    /** A status name for messages; kept here so the snapshot and the audit line agree. */
    static String statusName(OrderStatus status) {
        return status == null ? "UNKNOWN" : status.name();
    }
}
