package com.shifa.oms.order;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.User;
import com.shifa.oms.auth.UserRepository;
import com.shifa.oms.common.ResourceNotFoundException;
import com.shifa.oms.common.ValidationException;
import com.shifa.oms.inventory.StockService;
import com.shifa.oms.ledger.Voucher;
import com.shifa.oms.ledger.VoucherRepository;
import com.shifa.oms.ledger.autopost.SourceType;
import com.shifa.oms.order.dto.DeletedOrderDetailResponse;
import com.shifa.oms.order.dto.DeletedOrderResponse;
import com.shifa.oms.platform.outbox.OutboxEventPublisher;
import com.shifa.oms.product.Product;
import com.shifa.oms.product.ProductRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Admin "delete order" and "restore order": a reversible <strong>soft delete</strong> with a full
 * audit trail.
 *
 * <p>"Deleting" an order sets {@code orders.active = false}. The row, its children and its
 * history stay, but the order disappears from every list, dashboard, report, GST return and the
 * Profit &amp; Loss (an entity-level {@code @SQLRestriction}, plus {@code o.active = 1} on the
 * native aggregates). It is listed on the admin "Deleted orders" page until it is restored.
 *
 * <h2>POS (store) orders can be deleted after approval</h2>
 * A POS order is approved and completed in one step, so it has a posted sales voucher almost
 * immediately. Hiding it without touching the books would leave the General Ledger counting a sale
 * that the GST and P&amp;L reports no longer count. So deleting a POS order also:
 * <ul>
 *   <li>reverses each voucher it produced, on that voucher's own date
 *       ({@link OrderDeletionLedger});</li>
 *   <li>returns the stock of tracked products;</li>
 *   <li>refuses, with a plain message, when it would change something already final: a filed
 *       GSTR-1/3B month, a payment matched to a bank statement, a return or credit note, a courier
 *       shipment, or accounting still being posted ({@link OrderDeletionGuard}).</li>
 * </ul>
 * A restore posts the original vouchers again and takes the stock back, under the same guards.
 *
 * <h2>Audit</h2>
 * Every delete writes an {@link OrderDeletion} row in the same transaction (who, when, the reason,
 * a JSON snapshot of the order, and what was reversed), so a delete can never happen without its
 * record. A short entry also goes to the global audit log as a pointer.
 *
 * <p>Orders from other sources keep the original rule: an order that already has a ledger voucher
 * is refused and should be cancelled instead.
 */
@Service
public class OrderDeletionService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int REASON_MAX = 500;
    private static final int AUDIT_REASON_MAX = 300;

    private final OrderRepository orderRepository;
    private final OrderDeletionRepository deletionRepository;
    private final OrderDeletionVoucherRepository linkRepository;
    private final OrderDeletionLedger ledger;
    private final OrderDeletionGuard guard;
    private final VoucherRepository voucherRepository;
    private final StockService stockService;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final OutboxEventPublisher outboxEventPublisher;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    @Autowired
    public OrderDeletionService(OrderRepository orderRepository,
                                OrderDeletionRepository deletionRepository,
                                OrderDeletionVoucherRepository linkRepository,
                                OrderDeletionLedger ledger,
                                OrderDeletionGuard guard,
                                VoucherRepository voucherRepository,
                                StockService stockService,
                                ProductRepository productRepository,
                                UserRepository userRepository,
                                OutboxEventPublisher outboxEventPublisher,
                                AuditService auditService,
                                ObjectMapper objectMapper) {
        this.orderRepository = orderRepository;
        this.deletionRepository = deletionRepository;
        this.linkRepository = linkRepository;
        this.ledger = ledger;
        this.guard = guard;
        this.voucherRepository = voucherRepository;
        this.stockService = stockService;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.outboxEventPublisher = outboxEventPublisher;
        this.auditService = auditService;
        this.objectMapper = objectMapper;
    }

    // --- Delete ---------------------------------------------------------------

    /**
     * Deletes (deactivates) the order. ADMIN only; the controller enforces the role.
     *
     * <p>Throws 404 when the order does not exist or is already deleted, and 400
     * ({@link ValidationException}) when the delete would change something already final (see
     * {@link OrderDeletionGuard}) or no reason was given. Everything happens in one transaction,
     * so a refusal or a failure part-way (for example a closed financial year) leaves the order,
     * the ledger and the stock exactly as they were.
     *
     * @param reason why the order is being deleted (required, up to 500 characters)
     * @return the code of the deleted order (for the confirmation message)
     */
    @Transactional
    public String delete(Long id, String reason, AuthPrincipal admin) {
        String why = requireReason(reason);
        OrderEntity order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        boolean pos = order.getSource() == OrderSource.STORE;

        if (pos) {
            guard.requireDeletable(order, ledger.liveVouchers(id));
        } else {
            requireNoLedgerVoucher(order);
        }

        String code = order.getOrderCode();
        String status = OrderDeletionSnapshot.statusName(order.getOrderStatus());
        String salesperson = displayName(order.getCreatedBy());
        Long adminId = admin == null ? null : admin.userId();
        String adminName = admin == null ? null : admin.username();

        // The record is written FIRST so the accounting links can point at it, and finished
        // below once the effects are known. It is part of the same transaction either way.
        OrderDeletion deletion = deletionRepository.saveAndFlush(new OrderDeletion(
                id, code, order.getSource().name(), status, why, adminId, adminName,
                LocalDateTime.now(IST), toJson(OrderDeletionSnapshot.of(order, salesperson))));

        List<OrderDeletionVoucher> links = List.of();
        List<Map<String, Object>> stockReturned = List.of();
        if (pos) {
            try {
                links = ledger.reverseAll(deletion, id, why);
            } catch (ValidationException e) {
                // For example a closed financial year: say which order and that nothing changed.
                throw new ValidationException("Order " + code + " cannot be deleted: its accounting entries "
                        + "could not be reversed, so nothing was changed. " + e.getMessage());
            }
            stockReturned = returnStock(order, adminId);
        }

        Map<String, Object> snapshot = OrderDeletionSnapshot.of(order, salesperson);
        snapshot.put("ledger", ledgerSection(links));
        snapshot.put("stock", stockReturned);
        deletion.recordEffects(!links.isEmpty(), !stockReturned.isEmpty(), toJson(snapshot));
        deletionRepository.save(deletion);

        order.setActive(false);
        orderRepository.save(order);

        recordAudit(AuditActions.ORDER_DELETED, adminId, adminName, id,
                deleteSummary(order, pos, why, links.size(), stockReturned.size(), deletion.getId()));
        publishQueueRefresh(order, "ORDER_DELETED");
        return code;
    }

    // --- Restore --------------------------------------------------------------

    /**
     * Restores a deleted order (ADMIN only; the controller enforces the role). The order
     * reappears everywhere. For a POS order the reversed vouchers are posted again and the stock
     * is taken back, under the same guards as a delete (a filed GST month refuses it, and so does
     * stock that is no longer there). An order deleted before deletions were recorded is simply
     * reactivated. Restoring an order that is already active changes nothing.
     *
     * @param reason why the order is being restored (required, up to 500 characters)
     * @return the code of the restored order
     */
    @Transactional
    public String restore(Long id, String reason, AuthPrincipal admin) {
        String why = requireReason(reason);
        OrderEntity order = orderRepository.findByIdIncludingInactiveForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        String code = order.getOrderCode();
        if (order.isActive()) {
            return code;
        }
        Long adminId = admin == null ? null : admin.userId();
        String adminName = admin == null ? null : admin.username();
        boolean pos = order.getSource() == OrderSource.STORE;

        OrderDeletion deletion = deletionRepository
                .findFirstByOrderIdAndRestoredAtIsNullOrderByIdDesc(id).orElse(null);
        List<OrderDeletionVoucher> links = deletion == null
                ? List.of() : linkRepository.findByDeletionIdOrderByIdAsc(deletion.getId());

        if (pos) {
            List<LocalDate> dates = new ArrayList<>();
            if (order.getCreatedAt() != null) {
                dates.add(order.getCreatedAt().toLocalDate());
            }
            for (OrderDeletionVoucher link : links) {
                dates.add(link.getVoucherDate());
            }
            guard.requireOpenReturnPeriods(code, dates, true);
        }

        int reposted = 0;
        boolean stockTaken = false;
        if (deletion != null) {
            if (deletion.isStockReturned()) {
                reserveStock(order, adminId);
                stockTaken = true;
            }
            if (deletion.isLedgerReversed()) {
                try {
                    reposted = ledger.repostAll(deletion, why).size();
                } catch (ValidationException e) {
                    throw new ValidationException("Order " + code + " cannot be restored: its accounting "
                            + "entries could not be posted again, so nothing was changed. " + e.getMessage());
                }
            }
            deletion.markRestored(adminId, adminName, why, LocalDateTime.now(IST));
            deletionRepository.save(deletion);
        }

        order.setActive(true);
        orderRepository.save(order);

        StringBuilder summary = new StringBuilder("Restored order ").append(code)
                .append(". Reason: ").append(shorten(why, AUDIT_REASON_MAX)).append(". ");
        if (reposted > 0) {
            summary.append("Posted ").append(reposted).append(reposted == 1 ? " accounting entry" : " accounting entries")
                    .append(" again. ");
        }
        if (stockTaken) {
            summary.append("Took the stock back. ");
        }
        if (deletion == null) {
            summary.append("Deleted before deletions were recorded, so only the flag changed. ");
        } else {
            summary.append("Deletion record #").append(deletion.getId()).append('.');
        }
        recordAudit(AuditActions.ORDER_RESTORED, adminId, adminName, id, summary.toString().trim());
        publishQueueRefresh(order, "ORDER_RESTORED");
        return code;
    }

    // --- Deleted orders view --------------------------------------------------

    /**
     * The soft-deleted orders, most recently deleted first: the admin "Deleted orders" page. Each
     * row carries who deleted it, when and why. Orders deleted before deletions were recorded are
     * listed last and flagged {@code audited = false}.
     */
    @Transactional(readOnly = true)
    public List<DeletedOrderResponse> listDeleted() {
        List<OrderEntity> orders = orderRepository.findDeleted();
        if (orders.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = new LinkedHashSet<>();
        Set<Long> creators = new HashSet<>();
        for (OrderEntity order : orders) {
            ids.add(order.getId());
            if (order.getCreatedBy() != null) {
                creators.add(order.getCreatedBy());
            }
        }
        // Newest first, so the first deletion seen for an order is the one in force.
        Map<Long, OrderDeletion> inForce = new HashMap<>();
        for (OrderDeletion deletion : deletionRepository.findByOrderIdInAndRestoredAtIsNullOrderByIdDesc(ids)) {
            inForce.putIfAbsent(deletion.getOrderId(), deletion);
        }
        Map<Long, String> names = namesOf(creators);

        List<DeletedOrderResponse> rows = new ArrayList<>(orders.size());
        for (OrderEntity order : orders) {
            rows.add(toResponse(order, inForce.get(order.getId()), names));
        }
        // Stable sort: orders without a record keep the "most recently updated" order they came in.
        rows.sort(Comparator.comparing(DeletedOrderResponse::deletedAt,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return rows;
    }

    /** One deleted order with its snapshot and its full delete / restore history. */
    @Transactional(readOnly = true)
    public DeletedOrderDetailResponse deletedDetail(Long id) {
        OrderEntity order = orderRepository.findByIdIncludingInactive(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        if (order.isActive()) {
            throw new ResourceNotFoundException("Order " + order.getOrderCode() + " is not deleted.");
        }
        List<OrderDeletion> deletions = deletionRepository.findByOrderIdOrderByIdDesc(id);
        OrderDeletion inForce = deletions.stream().filter(d -> !d.isRestored()).findFirst().orElse(null);

        Set<Long> creators = new HashSet<>();
        if (order.getCreatedBy() != null) {
            creators.add(order.getCreatedBy());
        }
        DeletedOrderResponse summary = toResponse(order, inForce, namesOf(creators));
        JsonNode snapshot = inForce == null ? null : parse(inForce.getSnapshot());

        Map<Long, List<OrderDeletionVoucher>> linksByDeletion = new HashMap<>();
        Set<Long> voucherIds = new HashSet<>();
        if (!deletions.isEmpty()) {
            List<Long> deletionIds = deletions.stream().map(OrderDeletion::getId).toList();
            for (OrderDeletionVoucher link : linkRepository.findByDeletionIdInOrderByIdAsc(deletionIds)) {
                linksByDeletion.computeIfAbsent(link.getDeletionId(), k -> new ArrayList<>()).add(link);
                voucherIds.add(link.getOriginalVoucherId());
                addIfPresent(voucherIds, link.getReversalVoucherId());
                addIfPresent(voucherIds, link.getReplacementVoucherId());
            }
        }
        Map<Long, Voucher> vouchers = vouchersById(voucherIds);

        List<DeletedOrderDetailResponse.DeletionEvent> history = new ArrayList<>();
        for (OrderDeletion deletion : deletions) {
            List<DeletedOrderDetailResponse.VoucherEffect> effects = new ArrayList<>();
            for (OrderDeletionVoucher link : linksByDeletion.getOrDefault(deletion.getId(), List.of())) {
                effects.add(new DeletedOrderDetailResponse.VoucherEffect(
                        link.getLedgerSourceType(), link.getVoucherDate(),
                        referenceOf(vouchers, link.getOriginalVoucherId()),
                        referenceOf(vouchers, link.getReversalVoucherId()),
                        referenceOf(vouchers, link.getReplacementVoucherId())));
            }
            history.add(new DeletedOrderDetailResponse.DeletionEvent(
                    deletion.getId(), deletion.getOrderStatus(), deletion.getDeletedAt(),
                    deletion.getDeletedByName(), deletion.getReason(),
                    deletion.isLedgerReversed(), deletion.isStockReturned(),
                    deletion.getRestoredAt(), deletion.getRestoredByName(), deletion.getRestoreReason(),
                    effects));
        }
        return new DeletedOrderDetailResponse(summary, snapshot, history);
    }

    // --- Helpers --------------------------------------------------------------

    /**
     * The original rule for orders that are not POS orders: refused when a ledger voucher (Sales
     * at approval, or the COD delivery receipt) was posted, because only a POS delete reverses
     * the books. Such an order must be cancelled instead.
     */
    private void requireNoLedgerVoucher(OrderEntity order) {
        Long id = order.getId();
        boolean posted = voucherRepository.findBySourceTypeAndSourceId(SourceType.ORDER.name(), id).isPresent()
                || voucherRepository.findBySourceTypeAndSourceId(SourceType.ORDER_DELIVERY.name(), id).isPresent();
        if (posted) {
            throw new ValidationException("Order " + order.getOrderCode()
                    + " has been approved into the accounts ledger and cannot be deleted. "
                    + "Cancel it instead — a cancelled order is excluded from all sales figures.");
        }
    }

    /** Returns the stock of every tracked product on the order; returns what it returned. */
    private List<Map<String, Object>> returnStock(OrderEntity order, Long adminId) {
        List<Map<String, Object>> returned = new ArrayList<>();
        for (OrderLineItem line : order.getLineItems()) {
            Product product = trackedProduct(line);
            if (product == null) {
                continue;
            }
            stockService.returnToStock(product.getId(), line.getQuantity(),
                    "Order " + order.getOrderCode() + " deleted", adminId);
            returned.add(OrderDeletionSnapshot.stockEntry(product.getId(), product.getName(), line.getQuantity()));
        }
        return returned;
    }

    /** Takes the stock back on restore, refusing when there is not enough left. */
    private void reserveStock(OrderEntity order, Long adminId) {
        for (OrderLineItem line : order.getLineItems()) {
            Product product = trackedProduct(line);
            if (product == null) {
                continue;
            }
            try {
                stockService.recordSale(product, line.getQuantity(),
                        "Order " + order.getOrderCode() + " restored", adminId);
            } catch (ValidationException e) {
                throw new ValidationException("Order " + order.getOrderCode() + " cannot be restored: "
                        + e.getMessage() + " Add stock first, then restore the order.");
            }
        }
    }

    /** The catalogue product of a line when it tracks inventory, otherwise null. */
    private Product trackedProduct(OrderLineItem line) {
        if (line.getProductId() == null || line.getQuantity() <= 0) {
            return null;
        }
        Product product = productRepository.findById(line.getProductId()).orElse(null);
        return product != null && product.isTrackInventory() ? product : null;
    }

    private List<Map<String, Object>> ledgerSection(List<OrderDeletionVoucher> links) {
        if (links.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = new HashSet<>();
        for (OrderDeletionVoucher link : links) {
            ids.add(link.getOriginalVoucherId());
            addIfPresent(ids, link.getReversalVoucherId());
        }
        Map<Long, Voucher> vouchers = vouchersById(ids);
        List<Map<String, Object>> section = new ArrayList<>();
        for (OrderDeletionVoucher link : links) {
            section.add(OrderDeletionSnapshot.ledgerEntry(link.getLedgerSourceType(), link.getVoucherDate(),
                    vouchers.get(link.getOriginalVoucherId()), vouchers.get(link.getReversalVoucherId())));
        }
        return section;
    }

    private Map<Long, Voucher> vouchersById(Set<Long> ids) {
        Map<Long, Voucher> byId = new HashMap<>();
        if (!ids.isEmpty()) {
            for (Voucher voucher : voucherRepository.findAllById(ids)) {
                byId.put(voucher.getId(), voucher);
            }
        }
        return byId;
    }

    private static String referenceOf(Map<Long, Voucher> vouchers, Long id) {
        Voucher voucher = id == null ? null : vouchers.get(id);
        return voucher == null ? null : voucher.getVoucherReference();
    }

    private static void addIfPresent(Set<Long> ids, Long id) {
        if (id != null) {
            ids.add(id);
        }
    }

    private DeletedOrderResponse toResponse(OrderEntity order, OrderDeletion deletion, Map<Long, String> names) {
        return new DeletedOrderResponse(
                order.getId(),
                order.getOrderCode(),
                order.getSource() == null ? null : order.getSource().name(),
                order.getOrderStatus() == null ? null : order.getOrderStatus().name(),
                order.getPaymentStatus() == null ? null : order.getPaymentStatus().name(),
                order.getCustomerName(),
                order.getCustomerMobile(),
                order.getTotalAmount(),
                order.getAmountReceived(),
                order.getCreatedAt(),
                order.getCreatedBy() == null ? null : names.get(order.getCreatedBy()),
                deletion == null ? null : deletion.getId(),
                deletion == null ? null : deletion.getDeletedAt(),
                deletion == null ? null : deletion.getDeletedByName(),
                deletion == null ? null : deletion.getReason(),
                deletion != null && deletion.isLedgerReversed(),
                deletion != null && deletion.isStockReturned(),
                deletion != null);
    }

    private Map<Long, String> namesOf(Set<Long> userIds) {
        Map<Long, String> names = new HashMap<>();
        if (userRepository == null || userIds.isEmpty()) {
            return names;
        }
        for (User user : userRepository.findAllById(userIds)) {
            names.put(user.getId(), user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName() : user.getUsername());
        }
        return names;
    }

    private String displayName(Long userId) {
        if (userId == null) {
            return null;
        }
        return namesOf(Set.of(userId)).get(userId);
    }

    private static String deleteSummary(OrderEntity order, boolean pos, String why,
                                        int entries, int stockItems, Long deletionId) {
        StringBuilder summary = new StringBuilder("Deleted ").append(pos ? "POS order " : "order ")
                .append(order.getOrderCode())
                .append(" (status ").append(OrderDeletionSnapshot.statusName(order.getOrderStatus()))
                .append(", total ").append(plain(order.getTotalAmount()))
                .append(", received ").append(plain(order.getAmountReceived()))
                .append("). Reason: ").append(shorten(why, AUDIT_REASON_MAX)).append(". ");
        if (entries > 0) {
            summary.append("Reversed ").append(entries)
                    .append(entries == 1 ? " accounting entry. " : " accounting entries. ");
        }
        if (stockItems > 0) {
            summary.append("Returned stock for ").append(stockItems)
                    .append(stockItems == 1 ? " item. " : " items. ");
        }
        return summary.append("Deletion record #").append(deletionId).append('.').toString();
    }

    private void recordAudit(String action, Long adminId, String adminName, Long orderId, String summary) {
        if (auditService != null) {
            auditService.record(adminId, adminName, action, AuditActions.ENTITY_ORDER,
                    String.valueOf(orderId), summary);
        }
    }

    /** Tells connected counter and payment-queue screens the order left (or rejoined) their lists. */
    private void publishQueueRefresh(OrderEntity order, String marker) {
        if (outboxEventPublisher == null || order.getId() == null) {
            return;
        }
        if (order.getSource() == OrderSource.STORE) {
            outboxEventPublisher.publishCounterQueueChanged(order.getId(), order.getOrderCode());
        }
        if (order.getPaymentVerificationStatus() != null) {
            outboxEventPublisher.publishPaymentVerificationChanged(order.getId(), order.getOrderCode(), marker);
        }
    }

    private static String requireReason(String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.isEmpty()) {
            throw new ValidationException("A reason is required.");
        }
        if (trimmed.length() > REASON_MAX) {
            throw new ValidationException("The reason must be at most " + REASON_MAX + " characters.");
        }
        return trimmed;
    }

    private static String shorten(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    private static String plain(java.math.BigDecimal value) {
        return value == null ? "0" : value.toPlainString();
    }

    private String toJson(Map<String, Object> snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The order snapshot could not be written.", e);
        }
    }

    private JsonNode parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(json);
        } catch (JsonProcessingException e) {
            return null;
        }
    }
}
