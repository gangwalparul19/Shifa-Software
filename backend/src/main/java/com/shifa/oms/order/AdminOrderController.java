package com.shifa.oms.order;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.CurrentUserService;
import com.shifa.oms.auth.Role;
import com.shifa.oms.auth.SalespersonScopeResolver;
import com.shifa.oms.common.PageRequests;
import com.shifa.oms.common.PageResponse;
import com.shifa.oms.common.ValidationException;
import com.shifa.oms.courier.CourierAssignmentService;
import com.shifa.oms.courier.dto.AssignCourierRequest;
import com.shifa.oms.label.LabelService;
import com.shifa.oms.order.domain.PaymentStatus;
import com.shifa.oms.order.dto.ApprovalQueueItemResponse;
import com.shifa.oms.order.dto.ApproveOrderRequest;
import com.shifa.oms.order.dto.BulkActionResult;
import com.shifa.oms.order.dto.BulkOrderIdsRequest;
import com.shifa.oms.order.dto.BulkPreviewResponse;
import com.shifa.oms.order.dto.CancelOrderRequest;
import com.shifa.oms.order.dto.CorrectCreatedDateRequest;
import com.shifa.oms.order.dto.CorrectPaymentRequest;
import com.shifa.oms.order.dto.DeletedOrderDetailResponse;
import com.shifa.oms.order.dto.DeletedOrderResponse;
import com.shifa.oms.order.dto.OrderDeletionRequest;
import com.shifa.oms.order.dto.OrderResponse;
import com.shifa.oms.order.dto.OrderSummaryResponse;
import com.shifa.oms.order.dto.RejectOrderRequest;
import com.shifa.oms.order.dto.UpdateDeliveryMethodRequest;
import com.shifa.oms.order.dto.UpdateOrderRequest;
import com.shifa.oms.reconciliation.SettlementPaymentCategory;
import com.shifa.oms.statemachine.OrderStatus;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Admin order-approval, listing, and bulk-action endpoints (Req 9; ROADMAP 2.2
 * "Wave 2").
 *
 * <p>Restricted to the {@code ADMIN} role via method security; unauthenticated
 * callers get 401 and non-admins 403. The queue lists pending-approval orders
 * with the review details needed on screen (Req 9.1, 9.2); approve/reject route
 * through the state machine so only legal transitions apply (409 otherwise), and
 * reject requires a non-blank reason (400 otherwise, Req 9.3, 9.4).
 *
 * <p>Wave 2 adds a server-side paged/sorted/filtered orders table
 * ({@code GET /api/admin/orders}) plus bulk actions (approve / mark-packed /
 * label generation) that reuse the existing single-order services so the order
 * state machine is never bypassed.
 */
@RestController
@RequestMapping("/api/admin/orders")
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderController {

    /** Whitelist of API sort fields → JPA properties for the orders table. */
    private static final Map<String, String> SORT_WHITELIST = Map.of(
            "createdAt", "createdAt",
            "orderCode", "orderCode",
            "customerName", "customerName",
            "totalAmount", "totalAmount",
            "orderStatus", "orderStatus",
            "paymentStatus", "paymentStatus");

    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final AdminOrderService adminOrderService;
    private final BulkOrderService bulkOrderService;
    private final LabelService labelService;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;
    private final SalespersonScopeResolver scopeResolver;
    private final OrderService orderService;
    private final CourierAssignmentService courierAssignmentService;

    private final ChannelSummaryService channelSummaryService;
    private final DeliveryPartnerService deliveryPartnerService;
    private final OrderExportService orderExportService;
    private final OrderDeletionService orderDeletionService;

    public AdminOrderController(AdminOrderService adminOrderService,
                                BulkOrderService bulkOrderService,
                                LabelService labelService,
                                CurrentUserService currentUserService,
                                AuditService auditService,
                                SalespersonScopeResolver scopeResolver,
                                OrderService orderService,
                                CourierAssignmentService courierAssignmentService,
                                ChannelSummaryService channelSummaryService,
                                DeliveryPartnerService deliveryPartnerService,
                                OrderExportService orderExportService,
                                OrderDeletionService orderDeletionService) {
        this.adminOrderService = adminOrderService;
        this.bulkOrderService = bulkOrderService;
        this.labelService = labelService;
        this.currentUserService = currentUserService;
        this.auditService = auditService;
        this.scopeResolver = scopeResolver;
        this.orderService = orderService;
        this.courierAssignmentService = courierAssignmentService;
        this.channelSummaryService = channelSummaryService;
        this.deliveryPartnerService = deliveryPartnerService;
        this.orderExportService = orderExportService;
        this.orderDeletionService = orderDeletionService;
    }

    /**
     * ADMIN-only channel dashboard: order metrics split by origin channel
     * (portal vs Shopify) plus the combined total, over an optional date window,
     * so an admin can track and differentiate own-portal orders from the
     * auto-imported Shopify orders. Explicitly {@code hasRole('ADMIN')} (matching
     * the class default) so a salesperson/team lead/accountant can never see it.
     *
     * @param from inclusive lower-bound {@code created_at} date (yyyy-MM-dd), optional
     * @param to   inclusive upper-bound {@code created_at} date (yyyy-MM-dd), optional
     */
    @GetMapping("/channel-summary")
    @PreAuthorize("hasRole('ADMIN')")
    public com.shifa.oms.order.dto.ChannelSummaryResponse channelSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return channelSummaryService.summary(from, to);
    }

    /**
     * ADMIN-only delivery-partner dashboard: order metrics split by the three
     * fulfilment partners (QuikShipX courier / in-house "Ishika Enterprise" / POS
     * store) plus the combined total, over an optional date window — in transit,
     * delivered, cancelled, COD still to collect, revenue, etc. per partner.
     * Explicitly {@code hasRole('ADMIN')} (matching the class default).
     *
     * @param from inclusive lower-bound {@code created_at} date (yyyy-MM-dd), optional
     * @param to   inclusive upper-bound {@code created_at} date (yyyy-MM-dd), optional
     */
    @GetMapping("/delivery-partner-summary")
    @PreAuthorize("hasRole('ADMIN')")
    public com.shifa.oms.order.dto.DeliveryPartnerSummaryResponse deliveryPartnerSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return deliveryPartnerService.summary(from, to);
    }

    /**
     * Server-side paged / sorted / filtered orders list backing the Wave 2 admin
     * table (ROADMAP 2.2). Returns the {@link PageResponse} envelope.
     *
     * @param q             substring over order code / customer name / mobile (optional)
     * @param status        exact order lifecycle status (optional)
     * @param paymentStatus exact payment status (optional)
     * @param from          inclusive {@code created_at} lower-bound date, ISO {@code yyyy-MM-dd} (optional)
     * @param to            inclusive {@code created_at} upper-bound date, ISO {@code yyyy-MM-dd} (optional)
     * @param page          zero-based page index (default 0)
     * @param size          page size (default 20, capped at 100)
     * @param sort          {@code field,dir} — one of createdAt/orderCode/customerName/totalAmount/orderStatus/paymentStatus
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON','TEAM_LEAD','CA','PAYMENT_VERIFIER','CRM_LEAD')")
    public PageResponse<OrderSummaryResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) String statusGroup,
            @RequestParam(required = false) PaymentStatus paymentStatus,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Long createdBy,
            @RequestParam(required = false) String paymentCategory,
            @RequestParam(required = false) Long paymentAccountId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paymentTo,
            @RequestParam(required = false) String deliveryPartner,
            @RequestParam(required = false) String statuses) {
        // Salespeople see only the orders they punched; a team lead sees the orders
        // punched by their assigned salespeople; admin/accountant see all. The set
        // is resolved server-side (never from a client filter) so it can't be spoofed.
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        Collection<Long> creatorIds = resolveCreatorIds(actor, createdBy);
        Pageable pageable = PageRequests.of(page, size, sort, SORT_WHITELIST, DEFAULT_SORT);
        // Parse leniently so a stale pre-collapse group key (e.g. PACKAGING/COMPLETED)
        // maps to the new group instead of 400ing.
        OrderStatusGroup group = OrderStatusGroup.from(statusGroup);
        // Lenient: an unknown source from a stale client is ignored rather than 400ing.
        SourceFilter sourceFilter = SourceFilter.parse(source, false);
        SettlementPaymentCategory category = SettlementPaymentCategory.from(paymentCategory);
        validatePaymentDrillDown(category, paymentAccountId, paymentFrom, paymentTo);
        // Strict, unlike source: the dashboard builds these links itself, so an unknown value
        // is a bug to surface, not a stale client to tolerate.
        OrderFulfilmentFilter fulfilment = OrderFulfilmentFilter.parse(deliveryPartner, statuses);
        return PageResponse.of(
                adminOrderService.listOrders(
                        q, status, group, paymentStatus, from, to, pageable, creatorIds,
                        sourceFilter.exact(), sourceFilter.exclude(), category, paymentAccountId,
                        paymentFrom, paymentTo, fulfilment));
    }

    private static void validatePaymentDrillDown(SettlementPaymentCategory category,
                                                 Long accountId,
                                                 LocalDate from,
                                                 LocalDate to) {
        if (category == null) {
            if (accountId != null || from != null || to != null) {
                throw new ValidationException("A payment category is required for payment filters.");
            }
            return;
        }
        if (category == SettlementPaymentCategory.NAMED_ACCOUNT && accountId == null) {
            throw new ValidationException("A receiving account is required for named-account orders.");
        }
        if (category != SettlementPaymentCategory.NAMED_ACCOUNT && accountId != null) {
            throw new ValidationException("A receiving account can only be used with NAMED_ACCOUNT.");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new ValidationException("Payment end date cannot be before the start date.");
        }
    }

    /**
     * The creators whose orders the caller may list, resolved server-side so a client can
     * never widen it: salespeople see their own, a team lead their team's, admin and
     * accountant everyone ({@code null}). Only an ADMIN, or the view-only CRM Lead (who
     * already sees everything), may narrow it further to a single salesperson
     * ({@code createdBy}, e.g. tapping a leaderboard row); every other role stays bound to
     * its own scope.
     */
    private Collection<Long> resolveCreatorIds(AuthPrincipal actor, Long createdBy) {
        Collection<Long> creatorIds = scopeResolver.creatorScope(actor).orElse(null);
        if (createdBy != null && (actor.role() == Role.ADMIN || actor.role() == Role.CRM_LEAD)) {
            creatorIds = List.of(createdBy);
        }
        return creatorIds;
    }

    /**
     * The Orders {@code source} query parameter. {@code PORTAL} is a synthetic alias for
     * "everything except Shopify" (the default UI view); any real {@link OrderSource} name
     * (SHOPIFY, SALESPERSON, STORE, ...) is an exact match; blank means no filter.
     */
    private record SourceFilter(OrderSource exact, OrderSource exclude) {

        /**
         * @param strict when true an unknown value is a 400 (an export must never silently
         *               cover every source); when false it is ignored so stale clients of
         *               the list endpoint keep working.
         */
        static SourceFilter parse(String source, boolean strict) {
            if (source == null || source.isBlank()) {
                return new SourceFilter(null, null);
            }
            String value = source.trim();
            if ("PORTAL".equalsIgnoreCase(value)) {
                return new SourceFilter(null, OrderSource.SHOPIFY);
            }
            try {
                return new SourceFilter(OrderSource.valueOf(value.toUpperCase(Locale.ROOT)), null);
            } catch (IllegalArgumentException unknown) {
                if (strict) {
                    throw new ValidationException("Unknown order source: " + value);
                }
                return new SourceFilter(null, null);
            }
        }
    }

    /**
     * Exports the CURRENT filtered + scoped Orders list as CSV or Excel
     * (list-export enhancement). Accepts the same filter params as {@link #list}
     * and applies the identical server-resolved salesperson/team-lead scope, so
     * the file is exactly what the caller sees on screen (never wider). Capped at
     * {@link OrderExportService#MAX_ROWS} rows. Streamed as an attachment.
     *
     * @param format {@code xlsx} (default) or {@code csv}
     */
    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON','TEAM_LEAD','CA')")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) String statusGroup,
            @RequestParam(required = false) PaymentStatus paymentStatus,
            @RequestParam(required = false) String source,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String format,
            @RequestParam(required = false) Long createdBy,
            @RequestParam(required = false) String deliveryPartner,
            @RequestParam(required = false) String statuses) {
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        Collection<Long> creatorIds = resolveCreatorIds(actor, createdBy);
        OrderStatusGroup group = OrderStatusGroup.from(statusGroup);
        // Strict: an unknown source is a 400 here. Unlike the on-screen list, a file that
        // quietly covered every source would be mistaken for the filtered export.
        SourceFilter sourceFilter = SourceFilter.parse(source, true);
        OrderFulfilmentFilter fulfilment = OrderFulfilmentFilter.parse(deliveryPartner, statuses);
        OrderExportService.ExportResult result = orderExportService.export(
                q, status, group, paymentStatus, from, to, creatorIds,
                sourceFilter.exact(), sourceFilter.exclude(), fulfilment, format);
        auditService.record(AuditActions.ORDERS_EXPORTED, AuditActions.ENTITY_ORDER, null,
                "Exported orders list (" + result.filename() + ")");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(result.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + result.filename() + "\"")
                .body(result.content());
    }

    /** The approval queue of pending-approval orders with review details (Req 9.1, 9.2). */
    @GetMapping("/approval-queue")
    public List<ApprovalQueueItemResponse> approvalQueue() {
        return adminOrderService.approvalQueue();
    }

    /**
     * Approve a pending order → Approved (Req 9.3). Optionally carries the
     * delivery method the admin has chosen/overridden for this order
     * (in-house-delivery feature) — an absent/empty body approves with the
     * order's existing delivery method unchanged.
     */
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public OrderResponse approve(@PathVariable Long id,
                                 @Valid @RequestBody(required = false) ApproveOrderRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        String deliveryMethod = request != null ? request.deliveryMethod() : null;
        OrderResponse response = adminOrderService.approve(id, admin, deliveryMethod);
        auditService.record(AuditActions.ORDER_APPROVED, AuditActions.ENTITY_ORDER,
                String.valueOf(id), "Approved order " + response.orderCode());
        return response;
    }

    /** Reject a pending order with a required reason → Rejected (Req 9.4). */
    @PostMapping("/{id}/reject")
    public OrderResponse reject(@PathVariable Long id, @Valid @RequestBody RejectOrderRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        OrderResponse response = adminOrderService.reject(id, request.category(), request.reason(), admin);
        auditService.record(AuditActions.ORDER_REJECTED, AuditActions.ENTITY_ORDER,
                String.valueOf(id), "Rejected order " + response.orderCode() + ": " + request.reason());
        return response;
    }

    /**
     * Cancel an order with a required note → Cancelled (order-cancellation
     * feature). Works at any pre-delivery stage — including after a QuikShipX
     * tracking id (AWB) has been generated — and, for a QuikShipX order, requests
     * cancellation at the courier so the pickup is aborted. 400 if the note is
     * blank; 409 if the order is already delivered/closed/returned (a delivered
     * order is a Return, not a Cancel). The service records its own detailed audit
     * (with the courier-cancel outcome).
     */
    @PostMapping("/{id}/cancel")
    public CancelOrderResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelOrderRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        AdminOrderService.CancelResult result = adminOrderService.cancel(id, request.note(), admin);
        return new CancelOrderResponse(result.order(), result.courierCancelAttempted(),
                result.courierCancelAccepted(), result.courierMessage());
    }

    /** API response for a cancellation: the cancelled order + courier-cancel outcome. */
    public record CancelOrderResponse(OrderResponse order, boolean courierCancelAttempted,
                                      boolean courierCancelAccepted, String courierMessage) {
    }

    /**
     * Delete an order (ADMIN only via the class-level guard), with a mandatory reason.
     *
     * <p>The order is soft-deleted: it disappears from every list, dashboard, report and GST
     * return and is listed on the "Deleted orders" page until restored. A POS order may be deleted
     * even after approval; its accounting entries are reversed and its stock returned, and every
     * step is recorded (see {@link OrderDeletionService}). 404 if the order does not exist or is
     * already deleted; 400 when the delete would change something already final (a filed GST
     * month, a bank-reconciled payment, a return, accounting still being posted) or the reason
     * is missing. A POST rather than a DELETE because the reason travels in the body.
     */
    @PostMapping("/{id}/delete")
    public DeleteOrderResponse delete(@PathVariable Long id, @Valid @RequestBody OrderDeletionRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        String code = orderDeletionService.delete(id, request.reason(), admin);
        return new DeleteOrderResponse(id, code);
    }

    /** API response for a delete: the removed order id + code (for the confirmation toast). */
    public record DeleteOrderResponse(Long id, String orderCode) {
    }

    /**
     * The soft-deleted (inactive) orders, newest-deleted first — the admin
     * "Deleted orders" view (ADMIN only via the class-level guard). These are the
     * orders hidden everywhere else by the soft-delete flag; this is the one place
     * they are listed so an admin can review and restore them.
     */
    @GetMapping("/deleted")
    public List<DeletedOrderResponse> deleted() {
        return orderDeletionService.listDeleted();
    }

    /**
     * One deleted order with the snapshot taken when it was deleted and its full delete / restore
     * history (ADMIN only). 404 if the order does not exist or is not deleted.
     */
    @GetMapping("/deleted/{id}")
    public DeletedOrderDetailResponse deletedDetail(@PathVariable Long id) {
        return orderDeletionService.deletedDetail(id);
    }

    /**
     * Restore a previously deleted order (ADMIN only), with a mandatory reason. The order
     * reappears across the whole app; a POS order's accounting entries are posted again and its
     * stock taken back. 404 if no order with that id exists; 400 when the restore would change a
     * filed GST month or the stock is no longer available.
     */
    @PostMapping("/{id}/restore")
    public DeleteOrderResponse restore(@PathVariable Long id, @Valid @RequestBody OrderDeletionRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        String code = orderDeletionService.restore(id, request.reason(), admin);
        return new DeleteOrderResponse(id, code);
    }

    /**
     * Admin edit-order (edit-order feature): corrects the customer / shipping /
     * line-item / lead-source / note / GSTIN / discount details a salesperson
     * entered. Re-prices the edited items through the same pricing engine used
     * at creation and reconciles tracked-product stock. Only allowed while the
     * order is still {@code Pending_Admin_Approval} or {@code Approved} — a 409
     * ({@code ORDER_NOT_EDITABLE}) is returned once fulfilment has begun.
     */
    @PutMapping("/{id}")
    public OrderResponse update(@PathVariable Long id, @Valid @RequestBody UpdateOrderRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        // The field-level "what changed" ORDER_UPDATED audit is recorded inside
        // OrderService.updateOrder (co-located with the actual field mutation, so
        // it captures the real old→new diff). No duplicate bare audit here.
        return orderService.updateOrder(id, request, admin);
    }

    /**
     * Corrects the upfront payment amount, payment method, or receiving account
     * after order entry. This is intentionally separate from the general order
     * edit and is ADMIN-only. The service records the before/after correction,
     * resets payment verification, and queues any ledger delta.
     */
    @PutMapping("/{id}/payment-details")
    public OrderResponse correctPayment(@PathVariable Long id,
                                        @Valid @RequestBody CorrectPaymentRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        return orderService.correctPayment(id, request, admin);
    }

    /**
     * Corrects the calendar date on which the order was punched. The service
     * preserves the original IST time-of-day, blocks downstream accounting/
     * fulfilment artifacts, and records a dedicated audit event.
     */
    @PutMapping("/{id}/created-date")
    public OrderResponse correctCreatedDate(@PathVariable Long id,
                                             @Valid @RequestBody CorrectCreatedDateRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        return orderService.correctCreatedAt(id, request, admin);
    }

    /**
     * Admin "save delivery method" (change-delivery-method feature): sets/changes
     * the order's delivery partner ({@code QUIKSHIPX} or {@code IN_HOUSE}) and
     * saves it WITHOUT approving the order. Previously the delivery method could
     * only be persisted as a side effect of approving; this lets an admin correct
     * it on a still-pending order on its own. Only allowed while the order is
     * pre-dispatch (409 once handed to a courier). A Counter Sale cannot be set to
     * QUIKSHIPX (400). The service records its own ORDER_UPDATED audit with the
     * old→new change; no status change / label / QuikShipX trigger.
     */
    @PutMapping("/{id}/delivery-method")
    public OrderResponse updateDeliveryMethod(@PathVariable Long id,
                                              @Valid @RequestBody UpdateDeliveryMethodRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        return adminOrderService.updateDeliveryMethod(id, request.deliveryMethod(), admin);
    }

    /**
     * Manually attaches a courier name + AWB to an order (ADMIN only; "assign
     * courier early" enhancement). Usable any time before dispatch so the
     * internal label's courier barcode can render as soon as staff know the
     * courier + AWB, rather than waiting for automatic in-house assignment
     * (which only runs after dispatch). Does not change the order's lifecycle
     * status.
     */
    @PostMapping("/{id}/assign-courier")
    public void assignCourier(@PathVariable Long id, @Valid @RequestBody AssignCourierRequest request) {
        courierAssignmentService.manuallyAssign(
                id, request.courierName(), request.awb(), request.trackingUrl());
        auditService.record(AuditActions.COURIER_MANUALLY_ASSIGNED, AuditActions.ENTITY_ORDER,
                String.valueOf(id),
                "Manually assigned courier " + request.courierName()
                        + " (AWB " + request.awb()
                        + (request.trackingUrl() == null || request.trackingUrl().isBlank()
                            ? "" : ", tracking link")
                        + ")");
    }

    /**
     * The known delivery partners (courier companies), alphabetical (delivery-
     * partner dropdown enhancement): backs the "Assign courier" modal's picker
     * so the admin selects a known partner (e.g. QuikShipX, Blue Dart) instead
     * of free-typing a name that could create a duplicate/typo'd company.
     */
    @GetMapping("/courier-companies")
    public List<com.shifa.oms.courier.dto.CourierCompanyResponse> courierCompanies() {
        return courierAssignmentService.listCompanies().stream()
                .map(com.shifa.oms.courier.dto.CourierCompanyResponse::from)
                .toList();
    }

    /** Read-only eligibility preview; final mutations still re-check each order. */
    @PostMapping("/bulk-preview")
    public BulkPreviewResponse bulkPreview(
            @RequestParam String action,
            @Valid @RequestBody BulkOrderIdsRequest request) {
        return bulkOrderService.preview(action, request.ids());
    }

    /**
     * Bulk-approve the given pending orders (ROADMAP 2.2). Each eligible order is
     * approved via the existing approval service (state machine + auto label);
     * ineligible ids are reported in {@code skipped} with a reason so the UI can
     * show partial success. Response: {@code { succeeded: [...], skipped: [{id, reason}] }}.
     */
    @PostMapping("/bulk-approve")
    public BulkActionResult bulkApprove(@Valid @RequestBody BulkOrderIdsRequest request) {
        AuthPrincipal admin = currentUserService.requireCurrentUser();
        BulkActionResult result = bulkOrderService.bulkApprove(request.ids(), admin);
        result.succeeded().forEach(id -> auditService.record(
                AuditActions.ORDER_APPROVED, AuditActions.ENTITY_ORDER,
                String.valueOf(id), "Bulk-approved order " + id));
        return result;
    }

    /**
     * Bulk mark-as-packed for orders currently in {@code Label_Generated}
     * (ROADMAP 2.2). Reuses the packing scan transition per id; ineligible ids
     * are reported in {@code skipped}. Response shape matches bulk-approve.
     */
    @PostMapping("/bulk-mark-packed")
    public BulkActionResult bulkMarkPacked(@Valid @RequestBody BulkOrderIdsRequest request) {
        AuthPrincipal actor = currentUserService.requireCurrentUser();
        return bulkOrderService.bulkMarkPacked(request.ids(), actor);
    }

    /**
     * Bulk internal-label generation (ROADMAP 2.2): returns a single merged PDF
     * containing one internal-label block per requested order, reusing the
     * existing label PDF generator. Streamed as an {@code application/pdf}
     * attachment. An unknown order id yields a 404.
     */
    @PostMapping("/bulk-labels")
    public ResponseEntity<byte[]> bulkLabels(@Valid @RequestBody BulkOrderIdsRequest request) {
        byte[] pdf = labelService.bulkInternalLabelPdf(request.ids());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"order-labels.pdf\"")
                .body(pdf);
    }
}
