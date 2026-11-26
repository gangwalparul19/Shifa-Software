package com.shifa.oms.order;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.Role;
import com.shifa.oms.auth.SalespersonScopeResolver;
import com.shifa.oms.auth.UserRepository;
import com.shifa.oms.common.ResourceNotFoundException;
import com.shifa.oms.common.ValidationException;
import com.shifa.oms.courier.CourierRecordRepository;
import com.shifa.oms.courier.TrackingService;
import com.shifa.oms.crm.domain.CustomerRiskCalculator;
import com.shifa.oms.crm.domain.CustomerRiskLevel;
import com.shifa.oms.gst.domain.Gstin;
import com.shifa.oms.gst.filing.ReturnFilingRepository;
import com.shifa.oms.gst.filing.domain.FilingStatus;
import com.shifa.oms.gst.filing.domain.ReturnType;
import com.shifa.oms.inventory.StockMovementType;
import com.shifa.oms.inventory.StockService;
import com.shifa.oms.label.LabelService;
import com.shifa.oms.ledger.VoucherRepository;
import com.shifa.oms.ledger.autopost.SourcePostingLogRepository;
import com.shifa.oms.ledger.autopost.OrderDateLedgerCorrectionService;
import com.shifa.oms.notification.ShipmentMilestoneNotifier;
import com.shifa.oms.order.domain.DiscountType;
import com.shifa.oms.order.domain.Money;
import com.shifa.oms.order.domain.OrderPricing;
import com.shifa.oms.order.domain.PaymentCalculation;
import com.shifa.oms.order.domain.PaymentCalculator;
import com.shifa.oms.order.domain.PaymentStatus;
import com.shifa.oms.order.dto.CollectBalanceRequest;
import com.shifa.oms.order.dto.CreateOrderRequest;
import com.shifa.oms.order.dto.CorrectCreatedDateRequest;
import com.shifa.oms.order.dto.CorrectPaymentRequest;
import com.shifa.oms.order.dto.CustomerPrefillResponse;
import com.shifa.oms.order.dto.DuplicateCheckResponse;
import com.shifa.oms.order.dto.LineItemRequest;
import com.shifa.oms.order.dto.OrderResponse;
import com.shifa.oms.order.dto.OrderPaymentResponse;
import com.shifa.oms.order.dto.OrderSummaryResponse;
import com.shifa.oms.order.dto.PaymentScreenshotResponse;
import com.shifa.oms.order.dto.StoreLineItemRequest;
import com.shifa.oms.order.dto.StoreOrderRequest;
import com.shifa.oms.order.dto.UpdateOrderRequest;
import com.shifa.oms.platform.outbox.OutboxEvent;
import com.shifa.oms.platform.outbox.OutboxEventPublisher;
import com.shifa.oms.platform.outbox.OutboxEventRepository;
import com.shifa.oms.platform.storage.StorageService;
import com.shifa.oms.product.Product;
import com.shifa.oms.quikshipx.QuikShipXProperties;
import com.shifa.oms.product.ProductImage;
import com.shifa.oms.product.ProductImageRepository;
import com.shifa.oms.product.ProductRepository;
import com.shifa.oms.quikshipx.OrderShipmentRepository;
import com.shifa.oms.reconciliation.ReceivableRepository;
import com.shifa.oms.reconciliation.SettlementAllocation;
import com.shifa.oms.reconciliation.SettlementAllocationRepository;
import com.shifa.oms.reconciliation.SettlementTargetType;
import com.shifa.oms.reconciliation.domain.ReceivableType;
import com.shifa.oms.settings.AppSettings;
import com.shifa.oms.settings.BankAccountRepository;
import com.shifa.oms.settings.BankAccountType;
import com.shifa.oms.settings.PaymentMethod;
import com.shifa.oms.settings.PaymentMethodService;
import com.shifa.oms.settings.SettingsService;
import com.shifa.oms.statemachine.OrderStatus;
import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Order / OMS application service (design: "Order / OMS Module").
 *
 * <p>Owns creation of the order aggregate for the staff entry paths — salesperson
 * order entry ({@code POST /api/orders}, Req 7), in-shop store sales, and lead
 * conversion — plus role-scoped search / detail
 * (Req 22.1, 5.5), duplicate detection (Req 22.2), and payment-screenshot
 * retrieval (Req 21.2). All money math is delegated to the pure
 * {@link PaymentCalculator}; the initial status is {@link OrderStatus#INITIAL}
 * ({@code Pending_Admin_Approval}) with a creation status-history row (Req 8.2,
 * 8.4, 7.11, 3.6). Line items, payment capture, and history persist atomically
 * with the order.
 *
 * <p><strong>Zero-total guard</strong>: order creation is rejected when
 * {@code Total_Amount <= 0} — an order must have a positive total — applied to
 * every entry path.
 */
@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private static final String SOURCE_SALESPERSON = "SALESPERSON";
    /** Actor/source label recorded on an in-shop (POS / store) order's history rows. */
    private static final String SOURCE_STORE = "STORE";

    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final OrderCodeGenerator orderCodeGenerator;
    private final StorageService storageService;
    private final SalespersonScopeResolver scopeResolver;
    private final TrackingService trackingService;
    private final StockService stockService;
    private final ProductImageRepository productImageRepository;
    /**
     * QuikShipX punch hook (nullable): when the integration is enabled, a
     * {@code QUIKSHIPX_CREATE} outbox event is enqueued on order creation so the
     * shipment is published to QuikShipX out-of-band. Null in unit tests that use
     * the legacy constructor — the hook is then skipped.
     */
    private final OutboxEventPublisher outboxEventPublisher;
    private final QuikShipXProperties quikShipXProperties;
    /** QuikShipX shipment mirror (nullable): enriches order-detail reads. */
    private final OrderShipmentRepository orderShipmentRepository;
    /**
     * Staff directory (nullable): resolves the order's {@code created_by} to the
     * salesperson's display name for the order-detail drawer. Null under the
     * legacy test constructor — the name is then omitted.
     */
    private final UserRepository userRepository;
    /**
     * Central workflow (nullable): used by {@link #resubmit} to transition a
     * reworked REJECTED/PAYMENT_REJECTED order back to PENDING_ADMIN_APPROVAL via
     * the authority + history + audit pipeline. Null under the legacy test
     * constructor — resubmit then requires the full constructor.
     */
    private final OrderWorkflowService orderWorkflowService;
    /**
     * Audit trail (nullable): records a field-level "what changed" ORDER_UPDATED
     * entry (who/what/when) whenever an order's details are edited or resubmitted.
     * Null under the legacy test constructor — the audit is then skipped.
     */
    private final AuditService auditService;
    /**
     * Company/GST settings (nullable): read at order creation to decide whether
     * config-driven auto-approval (V73) applies. Null under the legacy test
     * constructor — auto-approval is then skipped (orders stay pending), so unit
     * tests see the unchanged manual-approval behaviour.
     */
    private final SettingsService settingsService;
    /**
     * Internal label generation (nullable): used by the auto-approval path to
     * generate the shipping label on approval, exactly as the admin approve does.
     * Null under the legacy test constructor.
     */
    private final LabelService labelService;
    /**
     * Receivables (nullable): used by the store-order fast-forward to record the
     * COD receivable for a PARTIALLY-paid counter (STORE_PICKUP) sale when it is
     * closed out, exactly as an in-house COD delivery does
     * ({@code ManualDeliveryService}). Null under the legacy test constructors —
     * the receivable is then skipped (the balance still rides on the order's
     * {@code customer_outstanding} via the COD amount), so those unit tests are
     * unaffected.
     */
    private final ReceivableRepository receivableRepository;
    /**
     * Customer shipment-milestone WhatsApp (nullable): fires the "order placed"
     * COD message at creation (the scan-driven picked-up / departed / out-for-
     * delivery milestones are fired from the courier scan path, not here). Null
     * under the legacy test constructors — the message is then skipped.
     */
    private final ShipmentMilestoneNotifier milestoneNotifier;

    /** Used to refresh the managed order after the narrow native created_at update. */
    private EntityManager entityManager;

    /** Optional in MVC slice tests; present in the full JPA application context. */
    @Autowired(required = false)
    void setEntityManager(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** Optional bank-account master; setter injection preserves legacy test constructors. */
    private BankAccountRepository bankAccountRepository;
    /** Optional payment repository used to flag reused UTRs at capture time. */
    private OrderPaymentRepository orderPaymentRepository;
    /**
     * Optional payment-method master (admin-managed under Settings). Null under the legacy unit
     * constructors, in which case the historical built-in codes are used.
     */
    private PaymentMethodService paymentMethodService;
    /** Durable correction history and ledger source; setter-injected to preserve test constructors. */
    private PaymentCorrectionRepository paymentCorrectionRepository;
    /** Existing settlement evidence; corrections are blocked once a payment is allocated. */
    private SettlementAllocationRepository settlementAllocationRepository;
    /** Existing PAYMENT ledger outbox rows, used to avoid double-posting a corrected receipt. */
    private OutboxEventRepository outboxEventRepository;
    /** Durable history for ADMIN-created-date corrections. */
    private OrderCreatedAtCorrectionRepository orderCreatedAtCorrectionRepository;
    /** Posted-voucher/source guards used to keep accounting periods immutable. */
    private VoucherRepository voucherRepository;
    private SourcePostingLogRepository sourcePostingLogRepository;
    /** GST filing state used to reject corrections touching a filed GSTR-1 month. */
    private ReturnFilingRepository returnFilingRepository;
    /** Coordinates reversal/repost of ORDER/PAYMENT vouchers for punched-date corrections. */
    private OrderDateLedgerCorrectionService orderDateLedgerCorrectionService;
    /** Courier artifacts make the original operational date immutable. */
    private CourierRecordRepository courierRecordRepository;

    /** Injected separately so historical unit constructors remain source-compatible. */
    @Autowired(required = false)
    void setBankAccountRepository(BankAccountRepository bankAccountRepository) {
        this.bankAccountRepository = bankAccountRepository;
    }

    @Autowired(required = false)
    void setPaymentMethodService(PaymentMethodService paymentMethodService) {
        this.paymentMethodService = paymentMethodService;
    }

    @Autowired(required = false)
    void setOrderPaymentRepository(OrderPaymentRepository orderPaymentRepository) {
        this.orderPaymentRepository = orderPaymentRepository;
    }

    @Autowired(required = false)
    void setPaymentCorrectionRepository(PaymentCorrectionRepository paymentCorrectionRepository) {
        this.paymentCorrectionRepository = paymentCorrectionRepository;
    }

    @Autowired(required = false)
    void setSettlementAllocationRepository(SettlementAllocationRepository settlementAllocationRepository) {
        this.settlementAllocationRepository = settlementAllocationRepository;
    }

    @Autowired(required = false)
    void setOutboxEventRepository(OutboxEventRepository outboxEventRepository) {
        this.outboxEventRepository = outboxEventRepository;
    }

    @Autowired(required = false)
    void setOrderCreatedAtCorrectionRepository(OrderCreatedAtCorrectionRepository repository) {
        this.orderCreatedAtCorrectionRepository = repository;
    }

    @Autowired(required = false)
    void setVoucherRepository(VoucherRepository voucherRepository) {
        this.voucherRepository = voucherRepository;
    }

    @Autowired(required = false)
    void setSourcePostingLogRepository(SourcePostingLogRepository sourcePostingLogRepository) {
        this.sourcePostingLogRepository = sourcePostingLogRepository;
    }

    @Autowired(required = false)
    void setReturnFilingRepository(ReturnFilingRepository returnFilingRepository) {
        this.returnFilingRepository = returnFilingRepository;
    }

    @Autowired(required = false)
    void setOrderDateLedgerCorrectionService(OrderDateLedgerCorrectionService service) {
        this.orderDateLedgerCorrectionService = service;
    }

    @Autowired(required = false)
    void setCourierRecordRepository(CourierRecordRepository courierRecordRepository) {
        this.courierRecordRepository = courierRecordRepository;
    }

    /** {@code vouchers.source_type} for a finalised sales order (matches AdminOrderService). */
    private static final String LEDGER_SOURCE_ORDER = "ORDER";
    /** Ledger source key for an administrator's payment delta correction. */
    private static final String LEDGER_SOURCE_PAYMENT_CORRECTION = "PAYMENT_CORRECTION";

    /** Actor label recorded on an auto-approval status-history / audit row. */
    private static final String SOURCE_AUTO_APPROVAL = "AUTO_APPROVAL";

    /** Legacy constructor (unit tests): no QuikShipX punch hook / enrichment / workflow / audit. */
    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        OrderCodeGenerator orderCodeGenerator,
                        StorageService storageService,
                        SalespersonScopeResolver scopeResolver,
                        TrackingService trackingService,
                        StockService stockService,
                        ProductImageRepository productImageRepository) {
        this(orderRepository, productRepository, orderCodeGenerator, storageService, scopeResolver,
                trackingService, stockService, productImageRepository, null, null, null, null, null, null);
    }

    /**
     * Pre-auto-approval constructor (kept for existing 14-arg test call sites):
     * delegates to the full constructor with no SettingsService/LabelService, so
     * auto-approval is a no-op and those unit tests keep the unchanged
     * manual-approval behaviour.
     */
    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        OrderCodeGenerator orderCodeGenerator,
                        StorageService storageService,
                        SalespersonScopeResolver scopeResolver,
                        TrackingService trackingService,
                        StockService stockService,
                        ProductImageRepository productImageRepository,
                        OutboxEventPublisher outboxEventPublisher,
                        QuikShipXProperties quikShipXProperties,
                        OrderShipmentRepository orderShipmentRepository,
                        UserRepository userRepository,
                        OrderWorkflowService orderWorkflowService,
                        AuditService auditService) {
        this(orderRepository, productRepository, orderCodeGenerator, storageService, scopeResolver,
                trackingService, stockService, productImageRepository, outboxEventPublisher,
                quikShipXProperties, orderShipmentRepository, userRepository, orderWorkflowService,
                auditService, null, null, null);
    }

    /**
     * Pre-store-receivable constructor (kept for the 16-arg store-order test call
     * site): delegates to the full constructor with no ReceivableRepository, so a
     * partial counter sale is still closed out to {@code COD_Collected} with the
     * balance on {@code customer_outstanding} but no persisted receivable row.
     */
    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        OrderCodeGenerator orderCodeGenerator,
                        StorageService storageService,
                        SalespersonScopeResolver scopeResolver,
                        TrackingService trackingService,
                        StockService stockService,
                        ProductImageRepository productImageRepository,
                        OutboxEventPublisher outboxEventPublisher,
                        QuikShipXProperties quikShipXProperties,
                        OrderShipmentRepository orderShipmentRepository,
                        UserRepository userRepository,
                        OrderWorkflowService orderWorkflowService,
                        AuditService auditService,
                        SettingsService settingsService,
                        LabelService labelService) {
        this(orderRepository, productRepository, orderCodeGenerator, storageService, scopeResolver,
                trackingService, stockService, productImageRepository, outboxEventPublisher,
                quikShipXProperties, orderShipmentRepository, userRepository, orderWorkflowService,
                auditService, settingsService, labelService, null, null);
    }

    /**
     * Pre-milestone-notifier constructor (kept for the 17-arg store-order test
     * call site): delegates to the full constructor with no
     * {@link ShipmentMilestoneNotifier}, so the
     * order-placed COD WhatsApp is skipped in those unit tests.
     */
    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        OrderCodeGenerator orderCodeGenerator,
                        StorageService storageService,
                        SalespersonScopeResolver scopeResolver,
                        TrackingService trackingService,
                        StockService stockService,
                        ProductImageRepository productImageRepository,
                        OutboxEventPublisher outboxEventPublisher,
                        QuikShipXProperties quikShipXProperties,
                        OrderShipmentRepository orderShipmentRepository,
                        UserRepository userRepository,
                        OrderWorkflowService orderWorkflowService,
                        AuditService auditService,
                        SettingsService settingsService,
                        LabelService labelService,
                        ReceivableRepository receivableRepository) {
        this(orderRepository, productRepository, orderCodeGenerator, storageService, scopeResolver,
                trackingService, stockService, productImageRepository, outboxEventPublisher,
                quikShipXProperties, orderShipmentRepository, userRepository, orderWorkflowService,
                auditService, settingsService, labelService, receivableRepository, null);
    }

    @Autowired
    public OrderService(OrderRepository orderRepository,
                        ProductRepository productRepository,
                        OrderCodeGenerator orderCodeGenerator,
                        StorageService storageService,
                        SalespersonScopeResolver scopeResolver,
                        TrackingService trackingService,
                        StockService stockService,
                        ProductImageRepository productImageRepository,
                        OutboxEventPublisher outboxEventPublisher,
                        QuikShipXProperties quikShipXProperties,
                        OrderShipmentRepository orderShipmentRepository,
                        UserRepository userRepository,
                        OrderWorkflowService orderWorkflowService,
                        AuditService auditService,
                        SettingsService settingsService,
                        LabelService labelService,
                        ReceivableRepository receivableRepository,
                        ShipmentMilestoneNotifier milestoneNotifier) {
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.orderCodeGenerator = orderCodeGenerator;
        this.storageService = storageService;
        this.scopeResolver = scopeResolver;
        this.trackingService = trackingService;
        this.stockService = stockService;
        this.productImageRepository = productImageRepository;
        this.outboxEventPublisher = outboxEventPublisher;
        this.quikShipXProperties = quikShipXProperties;
        this.orderShipmentRepository = orderShipmentRepository;
        this.userRepository = userRepository;
        this.orderWorkflowService = orderWorkflowService;
        this.auditService = auditService;
        this.settingsService = settingsService;
        this.labelService = labelService;
        this.receivableRepository = receivableRepository;
        this.milestoneNotifier = milestoneNotifier;
    }

    // --- Creation: salesperson order entry (Req 7) --------------------------

    /**
     * Creates a salesperson-punched order. Rates pre-fill from the product sale
     * price and are overridable per line (Req 7.2, 7.3); totals and payment
     * classification come from {@link PaymentCalculator} (Req 7.4-7.10); a
     * payment screenshot is mandatory when money was received (Req 7.6). The
     * order starts in {@code Pending_Admin_Approval} recorded as {@code createdBy}
     * the acting user (Req 7.11, 5.5).
     */
    @Transactional
    public OrderResponse createSalespersonOrder(CreateOrderRequest request, AuthPrincipal actor) {
        // Lead-source capture (Req 4.1, 4.2, 4.5): presence + membership + note length,
        // rejected as HTTP 400 before anything is priced or persisted. Persisted
        // distinctly from Order_Source (the order-record provenance).
        OrderCreationValidator.requireLeadSource(request.leadSource());
        OrderCreationValidator.validateLeadSourceNote(request.leadSourceNote());

        List<PricedLine> priced = priceLines(request.items());
        // Price the order through the pure engine (product-catalog-pricing-gst
        // Req 6-8): resolve the order-level discount (FLAT/PERCENT), apportion it,
        // extract per-line GST from the GST-inclusive amounts, and round the
        // payable total to the nearest whole rupee. The total is the NET payable
        // (subtotal - discount), so COD/remaining below already reflect the
        // discount and the invoice grand total stays reconciled.
        OrderPricing.DiscountSpec discountSpec = OrderPricing.DiscountSpec.of(
                DiscountType.from(request.discountType()), request.discountValue());
        OrderPricing.PricedOrder pricedOrder = OrderPricing.compute(toPricingLines(priced), discountSpec);
        Money total = Money.of(pricedOrder.total());
        requirePositiveTotal(total);

        // Same-day duplicate guard: a customer can reach two salespeople the same
        // day and get the SAME items punched twice. Reject a second active order for
        // the same mobile on the same calendar day (IST) ONLY when it repeats at
        // least one product from an existing order today — a customer may legitimately
        // place several orders the same day for DIFFERENT items. The message names the
        // existing order + who placed it. Authoritative block; the server 400 also
        // surfaces on the New Order form at submit.
        Set<Long> newProductIds = priced.stream()
                .map(pl -> pl.product().getId())
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        requireNoSameDayDuplicate(request.customerMobile(), actor, newProductIds);

        Money received = Money.of(request.amountReceived());
        // Minimum-upfront-payment policy (client: no COD/₹0 orders — only Full or
        // Partial payment, with at least ₹100 collected before the order proceeds).
        // Enforced at the order-entry boundary (the pure PaymentCalculator/COD model
        // is intentionally left intact for historical orders + derived reporting).
        requireMinimumUpfront(received, total);
        // Resolve the full ordered set of payment proofs (V65): the legacy single key
        // followed by any additional keys, de-duplicated. The first is the primary
        // proof. Sending only paymentScreenshotKey behaves exactly as before.
        List<String> screenshotKeys = effectiveScreenshotKeys(request);
        // Enforce screenshot-required rule before computing/persisting (Req 7.6). A
        // screenshot is now ALWAYS required because a payment (≥ ₹100 / full) is
        // always collected upfront; the rule below reads naturally from any proof.
        PaymentCalculator.requireScreenshotWhenPaid(received, OrderPaymentProofs.primary(screenshotKeys));
        // A fully-paid amount may have carried paise before the total was rounded
        // down; absorb ONLY that sub-rupee overage so a valid full payment isn't
        // rejected. A genuine over-payment (>= ₹1 above the total) still falls
        // through to classify() and is rejected (Req 7.10).
        Money overage = received.subtract(total);
        if (overage.compareTo(Money.ZERO) > 0 && overage.compareTo(Money.of(1L)) < 0) {
            received = total;
        }
        // Classify (also rejects amountReceived > total, Req 7.10).
        PaymentCalculation calc = PaymentCalculator.classify(total, received);
        PaymentCapture paymentCapture = resolvePaymentCapture(
                request.paymentMethod(), request.paymentAccountId(), request.paymentUtr(),
                calc.amountReceived().toBigDecimal(), null);
        // Salesperson/portal orders require a receiving account for every non-Cash
        // method. Cash is explicitly stored as CASH without account metadata; V116
        // restores that stable payment-method exception after V115's normalization.
        requireSalespersonReceivingAccount(paymentCapture, calc.amountReceived());
        requirePortalPaymentMethodAllowed(paymentCapture.method(), actor);

        // "Place on behalf of" (admin only): when an ADMIN punches the order for a
        // salesperson/team lead, attribute the order to that user (created_by +
        // creation-history actor + stock-movement credit) so it shows in their
        // scoped lists and counts toward their performance. A self order (or any
        // non-admin) resolves to the acting user.
        EffectiveCreator creator = resolveEffectiveCreator(request.onBehalfOfUserId(), actor);

        // India vs Outside India (V67): a domestic order keeps the structured
        // city/state/6-digit pincode; an international order captures a single
        // free-text address (in addressLine) with the destination country and
        // leaves the structured parts empty. This resolves + validates the address
        // for the chosen destination and yields the values to persist.
        ResolvedAddress addr = resolveAddress(request);

        OrderEntity order = new OrderEntity(
                orderCodeGenerator.generate(orderRepository::existsByOrderCode),
                OrderSource.SALESPERSON,
                creator.userId(),
                request.customerName(),
                request.customerMobile(),
                addr.addressLine(),
                addr.city(),
                addr.state(),
                addr.postalCode());
        order.setCountry(addr.country());

        // Lead-source fields persist on the order aggregate, distinct from Order_Source.
        order.setLeadSource(request.leadSource());
        order.setLeadSourceNote(request.leadSourceNote());
        order.setCustomerEmail(request.customerEmail());
        order.setNotes(trimToNull(request.notes()));
        order.setAlternateMobile(trimToNull(request.alternateMobile()));
        // Optional buyer GSTIN for GSTR-1 classification (gst-filing-compliance
        // Req 1.1). When non-blank it must match the standard 15-character GSTIN
        // format; a blank/null value is allowed (unregistered buyer). An invalid
        // GSTIN is rejected with a 400 via the global handler (Req 1.3).
        String buyerGstin = trimToNull(request.buyerGstin());
        if (buyerGstin != null && !Gstin.isValid(buyerGstin)) {
            throw new ValidationException(
                    "buyerGstin must be a valid 15-character GSTIN "
                            + "(2-digit state code, 10-character PAN, 1 entity digit, the letter Z, "
                            + "and 1 checksum character).");
        }
        order.setBuyerGstin(buyerGstin);

        // Per-order delivery method (QUIKSHIPX default, or IN_HOUSE to skip the
        // courier integration entirely). Blank/null → QUIKSHIPX. A Counter Sale
        // lead source (walk-in shop sale) always forces IN_HOUSE — no delivery
        // partner is ever involved, so neither QuikShipX nor courier assignment
        // is triggered for it (reuses every existing isInHouseDelivery() gate).
        order.setDeliveryMethod(effectiveDeliveryMethod(request.leadSource() == LeadSource.COUNTER_SALE
                ? DeliveryMethod.IN_HOUSE
                : parseDeliveryMethod(request.deliveryMethod())));

        // Every non-Shopify order must pass payment verification. Shopify imports
        // are the sole bypass because checkout and settlement happen externally.
        if (order.getSource() != OrderSource.SHOPIFY) {
            order.markPaymentPendingVerification();
        }

        populateAggregate(order, priced, calc, screenshotKeys, paymentCapture,
                creator.username(), SOURCE_SALESPERSON);

        // Snapshot the order-level discount (type + raw value + resolved amount)
        // so history and the response reflect it (Req 6.4). No-op amount when none.
        DiscountType discountType = discountSpec.type();
        order.applyOrderDiscount(
                discountType == DiscountType.NONE ? null : discountType.name(),
                discountType == DiscountType.NONE ? null : discountSpec.value(),
                pricedOrder.discount());

        // Reserve stock for tracked products within this transaction (Feature 1):
        // decrements on_hand + records a SALE movement, rejecting insufficient stock.
        reserveStock(priced, creator.userId(), order.getOrderCode());

        OrderEntity saved = orderRepository.save(order);
        // Manual approval is mandatory for every salesperson/portal order. The
        // retained V73 helper is intentionally a no-op for this source; it exists
        // only to keep old constructor compatibility while the setting is retired.
        maybeAutoApprove(saved, calc);
        // Real-time admin nudge: a freshly punched order lands in the approval
        // queue, so enqueue an ORDER_AWAITING_APPROVAL event in this same
        // transaction. The SSE relay surfaces it to connected admins; the row is
        // persisted regardless, so nothing is lost when no admin is online.
        // (It remains pending until the separate approval action.)
        publishAwaitingApproval(saved);
        publishPaymentAwaitingVerification(saved);
        // QuikShipX (publish-on-approval, NOT on punch): a salesperson punch
        // always leaves the order PENDING_ADMIN_APPROVAL, so this is a no-op —
        // the order is sent to QuikShipX only after manual approval.
        publishToQuikShipX(saved);
        // Acknowledge a COD order to the customer over WhatsApp the moment it is
        // punched (customer shipment notifications) — de-duped, and a no-op for
        // non-COD orders and under the legacy test constructors (notifier null).
        if (milestoneNotifier != null) {
            milestoneNotifier.orderPlaced(saved);
        }
        return OrderResponse.from(saved);
    }

    /**
     * Creates an in-shop (POS / counter) order for a walk-in customer
     * (store-order feature, ADMIN only). A store order deliberately differs from a
     * salesperson order:
     * <ul>
     *   <li>it is always a {@code COUNTER_SALE} → {@code IN_HOUSE}: no QuikShipX,
     *       no courier assignment, no delivery partner;</li>
     *   <li>NO payment screenshot is required (cash/UPI taken at the counter), the
     *       same-day-duplicate guard does not apply (a walk-in may buy the same item
     *       again), there is no ₹100 minimum-upfront rule, and the salesperson price
     *       band is not enforced (the admin sets the counter price);</li>
     *   <li>line items may be ad-hoc (a consultation fee, a one-off charge) as well
     *       as catalogue products;</li>
     *   <li>the address is optional (a walk-in may give only name + phone);</li>
     *   <li>it is tagged {@link OrderSource#STORE} with
     *       {@link DeliveryMethod#STORE_PICKUP} (handed over at the counter — no
     *       delivery partner, never enters a delivery/packing queue) so it shows as
     *       its own channel on the dashboard.</li>
     * </ul>
     * A store order is a completed counter sale, so it is always walked to a
     * terminal state immediately: fully paid → {@code CLOSED}; a partial payment →
     * {@code COD_COLLECTED} (the balance is moved onto a COD receivable, exactly as
     * an in-house COD delivery settles). It is NEVER left in a pre-terminal state.
     *
     * @param request the POS order payload
     * @param admin   the acting user (ADMIN, SALESPERSON or TEAM_LEAD); the order
     *                is attributed to them via {@code created_by}
     * @return the created (and possibly auto-closed) order
     */
    @Transactional
    public OrderResponse createStoreOrder(StoreOrderRequest request, AuthPrincipal admin) {
        List<PricedLine> priced = priceStoreLines(request.items());

        OrderPricing.DiscountSpec discountSpec = OrderPricing.DiscountSpec.of(
                DiscountType.from(request.discountType()), request.discountValue());
        OrderPricing.PricedOrder pricedOrder = OrderPricing.compute(toPricingLines(priced), discountSpec);
        Money total = Money.of(pricedOrder.total());
        requirePositiveTotal(total);

        // Payment: full or partial, taken at the counter. NO minimum upfront and NO
        // same-day-duplicate check (salesperson-flow guards that make no sense for a
        // walk-in sale), but a payment screenshot IS required when money is received
        // (proof of the counter payment), mirroring the salesperson order. A sub-rupee
        // overage from rounding is absorbed; a genuine over-payment is still rejected
        // by classify().
        Money received = Money.of(request.amountReceived());
        Money overage = received.subtract(total);
        if (overage.compareTo(Money.ZERO) > 0 && overage.compareTo(Money.of(1L)) < 0) {
            received = total;
        }
        List<String> screenshotKeys = storeScreenshotKeys(request);
        PaymentCalculator.requireScreenshotWhenPaid(received, OrderPaymentProofs.primary(screenshotKeys));
        PaymentCalculation calc = PaymentCalculator.classify(total, received);
        String storeMethod = request.paymentMethod() == null || request.paymentMethod().isBlank()
                ? "CASH" : request.paymentMethod();
        // POS accepts every active payment method, exactly like a salesperson order:
        // Cash needs no receiving account, while every other method must name the
        // receiving bank/QR account (enforced inside resolvePaymentCapture). The
        // Cash-for-salesperson restriction (requirePortalPaymentMethodAllowed) is NOT
        // applied here — POS is precisely where Cash is allowed for every role.
        PaymentCapture paymentCapture = resolvePaymentCapture(
                storeMethod, request.paymentAccountId(), request.paymentUtr(),
                calc.amountReceived().toBigDecimal(), null);

        // Address is optional for a counter sale (no delivery) — store whatever was
        // given, defaulting blanks so the NOT-NULL columns are satisfied.
        OrderEntity order = new OrderEntity(
                orderCodeGenerator.generate(orderRepository::existsByOrderCode),
                OrderSource.STORE,
                admin.userId(),
                request.customerName(),
                request.customerMobile(),
                blankToDash(request.addressLine()),
                trimToEmpty(request.city()),
                trimToEmpty(request.state()),
                trimToEmpty(request.postalCode()));

        // Always a counter sale handed over at the store → STORE_PICKUP. This is
        // neither a QuikShipX courier order nor an in-house delivery: there is NO
        // delivery partner at all and the order must never enter a delivery /
        // packing / dispatch queue. usesCourier() is false, so every QuikShipX /
        // courier gate skips it.
        order.setLeadSource(LeadSource.COUNTER_SALE);
        order.setDeliveryMethod(DeliveryMethod.STORE_PICKUP);
        order.setCustomerEmail(request.customerEmail());
        order.setNotes(trimToNull(request.notes()));
        order.setAlternateMobile(trimToNull(request.alternateMobile()));

        String buyerGstin = trimToNull(request.buyerGstin());
        if (buyerGstin != null && !Gstin.isValid(buyerGstin)) {
            throw new ValidationException(
                    "buyerGstin must be a valid 15-character GSTIN.");
        }
        order.setBuyerGstin(buyerGstin);

        // Any money taken at ring-up waits for the Payment Verifier. Shopify is the only
        // order source that bypasses verification. A POS order rung up with NOTHING paid
        // has no payment to verify yet: its whole amount is collected later by the POS
        // receptionist (collectCounterBalance), who records and accepts it at the counter.
        if (!calc.amountReceived().isZero()) {
            order.markPaymentPendingVerification();
        }

        populateAggregate(order, priced, calc, screenshotKeys, paymentCapture,
                admin.username(), SOURCE_STORE);

        DiscountType discountType = discountSpec.type();
        order.applyOrderDiscount(
                discountType == DiscountType.NONE ? null : discountType.name(),
                discountType == DiscountType.NONE ? null : discountSpec.value(),
                pricedOrder.discount());

        reserveStock(priced, admin.userId(), order.getOrderCode());

        OrderEntity saved = orderRepository.save(order);
        // STORE orders remain held at PENDING_ADMIN_APPROVAL. A fully paid one is released
        // when the Payment Verifier confirms the payment; one with a balance due stays held
        // until the POS receptionist has collected the rest. Shopify is the only source that
        // bypasses the verification gate.
        publishPaymentAwaitingVerification(saved);
        publishCounterQueueChanged(saved);
        return OrderResponse.from(saved);
    }

    /**
     * Releases a POS order once it is paid in full and its payment has been accepted. Called
     * by {@code PaymentVerificationService.verify} in the same transaction as the verification
     * decision, so a failed release rolls the decision back instead of leaving a falsely
     * verified held order.
     *
     * <p>A POS order with a balance still due is NOT released here: it stays held at
     * {@code PENDING_ADMIN_APPROVAL} until the POS receptionist has collected the rest
     * ({@link #collectCounterBalance}), which then performs the release. Nothing is posted to
     * the ledger and no receivable is created for an unpaid balance.
     */
    @Transactional
    public OrderResponse finalizeStoreOrderAfterPaymentVerification(Long orderId) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));
        if (order.getSource() != OrderSource.STORE) {
            return OrderResponse.from(order);
        }
        if (order.getPaymentVerificationStatus() != PaymentVerificationStatus.VERIFIED) {
            throw new ValidationException("The POS payment must be verified before the sale is released.");
        }
        if (order.getOrderStatus() != OrderStatus.PENDING_ADMIN_APPROVAL) {
            return OrderResponse.from(order);
        }
        if (releaseStoreOrderIfSettled(order, null)) {
            return OrderResponse.from(orderRepository.save(order));
        }
        // Balance still due: the order waits at the counter. Tell the receptionist's list.
        publishCounterQueueChanged(order);
        return OrderResponse.from(order);
    }

    /**
     * Releases a held POS order to {@code CLOSED} when it is fully paid, its payment is
     * accepted ({@code VERIFIED}), and it is still waiting at {@code PENDING_ADMIN_APPROVAL}.
     * Walks the in-house lifecycle through the central workflow (each hop records a history
     * row) and queues the single sales voucher, which books the whole sale as paid because the
     * order has no balance left.
     *
     * @param collectorName the person finishing the sale (shown on the history rows); a
     *                      {@code null} name falls back to the generic {@code STORE} label
     * @return {@code true} when the order was released, {@code false} when it must keep waiting
     */
    private boolean releaseStoreOrderIfSettled(OrderEntity order, String collectorName) {
        if (orderWorkflowService == null) {
            return false; // not wired (unit tests) → leave pending
        }
        if (order.getSource() != OrderSource.STORE
                || order.getOrderStatus() != OrderStatus.PENDING_ADMIN_APPROVAL
                || order.getPaymentVerificationStatus() != PaymentVerificationStatus.VERIFIED
                || order.getRemainingAmount() == null
                || order.getRemainingAmount().signum() > 0) {
            return false;
        }
        String actorName = collectorName == null || collectorName.isBlank() ? SOURCE_STORE : collectorName;
        Actor actor = Actor.user(actorName, Role.ADMIN, SOURCE_STORE);
        orderWorkflowService.applyTransition(order, OrderStatus.APPROVED, actor);
        if (outboxEventPublisher != null) {
            outboxEventPublisher.publishLedgerPost(LEDGER_SOURCE_ORDER, order.getId());
        }
        // A counter sale is handed over at the counter: there is no delivery to make, so
        // walk the full in-house lifecycle to DELIVERED and settle it as CLOSED. It is fully
        // paid, so the sales voucher already covers the cash: no delivery receipt, no
        // receivable, nothing outstanding.
        orderWorkflowService.applyTransition(order, OrderStatus.LABEL_GENERATED, actor);
        orderWorkflowService.applyTransition(order, OrderStatus.PACKED, actor);
        orderWorkflowService.applyTransition(order, OrderStatus.HANDED_TO_DELIVERY, actor);
        orderWorkflowService.applyTransition(order, OrderStatus.DELIVERED, actor);
        orderWorkflowService.applyTransition(order, OrderStatus.CLOSED, actor);
        order.setCustomerOutstanding(java.math.BigDecimal.ZERO);
        publishCounterQueueChanged(order);
        return true;
    }

    /**
     * Collects part or all of the balance on a POS order at the counter (POS receptionist).
     *
     * <p>The receptionist records the amount, payment method, receiving account, optional UTR
     * and the payment screenshot exactly as order entry does, and Cash is NOT exempt from the
     * screenshot. Each collection is its own {@code payments} row, tagged with who took it, so
     * the balance can be paid in instalments. The order amounts are recalculated; when the
     * total is matched the order is released to {@code CLOSED} (the customer picks the goods
     * up in store).
     *
     * <p>Acceptance: the receptionist accepts what they collect. If the order carried no
     * upfront payment (so nothing was ever sent to the Payment Verifier), the receptionist's
     * acceptance is recorded as the verification. If an upfront payment is still waiting for
     * the Payment Verifier, that decision is left untouched and the order is released when the
     * verifier acts.
     *
     * <p>Row-locked, so two people cannot collect the same balance twice. Refused once the
     * order has left the counter queue, when nothing is due, or when the amount exceeds what
     * is due.
     */
    @Transactional
    public OrderResponse collectCounterBalance(Long id, CollectBalanceRequest request, AuthPrincipal collector) {
        if (request == null || request.amount() == null) {
            throw new ValidationException("The amount to collect is required.");
        }
        OrderEntity order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        if (order.getSource() != OrderSource.STORE) {
            // A non-POS order is not part of the counter: report it as missing rather than
            // confirming it exists.
            throw new ResourceNotFoundException("Order " + id + " does not exist.");
        }
        if (order.getOrderStatus() != OrderStatus.PENDING_ADMIN_APPROVAL) {
            throw new ValidationException("Order " + order.getOrderCode()
                    + " is not waiting for a counter payment (status: " + order.getOrderStatus() + ").");
        }
        if (order.getRemainingAmount() == null || order.getRemainingAmount().signum() <= 0) {
            throw new ValidationException("Order " + order.getOrderCode() + " has no balance left to collect.");
        }

        Money total = Money.of(order.getTotalAmount());
        Money alreadyReceived = Money.of(order.getAmountReceived());
        Money balanceDue = total.subtract(alreadyReceived);
        Money collected = Money.of(request.amount());
        if (collected.compareTo(Money.ZERO) <= 0) {
            throw new ValidationException("The amount to collect must be greater than zero.");
        }
        if (collected.compareTo(balanceDue) > 0) {
            throw new ValidationException("The amount to collect (" + collected
                    + ") is more than the balance due (" + balanceDue + ").");
        }

        // Same proof rule as POS and salesperson entry: money received needs a screenshot,
        // Cash included.
        List<String> screenshotKeys = OrderPaymentProofs.keysOf(
                request.paymentScreenshotKey(), request.paymentScreenshotKeys());
        PaymentCalculator.requireScreenshotWhenPaid(collected, OrderPaymentProofs.primary(screenshotKeys));

        // Every active method is offered, exactly as at POS: Cash needs no receiving account,
        // any other method must name one (resolvePaymentCapture enforces it).
        String method = request.paymentMethod() == null || request.paymentMethod().isBlank()
                ? "CASH" : request.paymentMethod();
        PaymentCapture capture = resolvePaymentCapture(
                method, request.paymentAccountId(), request.paymentUtr(), collected.toBigDecimal(), order.getId());
        requireUtrNotReusedOnOrder(order, capture);

        PaymentCalculation calc = PaymentCalculator.classify(total, alreadyReceived.add(collected));
        String collectorName = resolveSalespersonName(collector.userId());
        if (collectorName == null) {
            collectorName = collector.username();
        }

        order.addPayment(new OrderPayment(
                collected.toBigDecimal(), OrderPaymentProofs.primary(screenshotKeys),
                capture.method(), capture.accountId(), capture.accountName(),
                capture.accountMasked(), capture.utr())
                .collectedBy(collector.userId(), collectorName));
        Set<String> attached = new java.util.HashSet<>();
        for (OrderPaymentScreenshot existing : order.getPaymentScreenshots()) {
            attached.add(existing.getStorageKey());
        }
        for (String key : screenshotKeys) {
            if (attached.add(key)) {
                order.addPaymentScreenshot(key, null, null, null, screenshotHash(key));
            }
        }
        order.applyAmounts(
                calc.totalAmount().toBigDecimal(),
                calc.amountReceived().toBigDecimal(),
                calc.remainingAmount().toBigDecimal(),
                calc.codAmount().toBigDecimal(),
                calc.paymentStatus());
        order.setCustomerOutstanding(calc.codAmount().toBigDecimal());

        if (order.getPaymentVerificationStatus() == null) {
            // Nothing was paid at ring-up, so nothing was ever sent to the Payment Verifier.
            // The receptionist who took and checked the money accepts it.
            order.recordPaymentVerification(PaymentVerificationStatus.VERIFIED, collector.userId(),
                    LocalDateTime.now(BUSINESS_ZONE), "Collected and accepted at the counter by " + collectorName);
        }

        boolean released = releaseStoreOrderIfSettled(order, collectorName);
        OrderEntity saved = orderRepository.save(order);

        if (auditService != null) {
            auditService.record(collector.userId(), collector.username(),
                    AuditActions.POS_BALANCE_COLLECTED, AuditActions.ENTITY_ORDER,
                    String.valueOf(saved.getId()),
                    "Collected " + collected + " by " + capture.method()
                            + (capture.accountName() == null ? "" : " into " + capture.accountName())
                            + " on POS order " + saved.getOrderCode()
                            + "; balance due " + calc.remainingAmount()
                            + (released ? "; sale completed" : ""));
        }
        publishCounterQueueChanged(saved);
        return OrderResponse.from(saved);
    }

    /**
     * Refuses a UTR/reference already recorded on another payment of the SAME order. The
     * cross-order duplicate check in {@code resolvePaymentCapture} deliberately ignores the
     * order's own payments, but the database allows a reference only once per receiving account.
     */
    private static void requireUtrNotReusedOnOrder(OrderEntity order, PaymentCapture capture) {
        if (capture.utr() == null || capture.accountId() == null) {
            return;
        }
        for (OrderPayment existing : order.getPayments()) {
            if (capture.accountId().equals(existing.getBankAccountId())
                    && capture.utr().equalsIgnoreCase(existing.getUtrNormalized())) {
                throw new ValidationException(
                        "This UTR/reference is already recorded on this order for the selected receiving account.");
            }
        }
    }

    /**
     * Once a balance has been collected at the counter, the order's money record is made of
     * several payments. The general order edit and the single-payment correction both assume
     * one upfront payment, so they are refused rather than being allowed to corrupt the total.
     */
    private static void requireNoCounterCollection(OrderEntity order) {
        for (OrderPayment payment : order.getPayments()) {
            if (payment.isCounterCollection()) {
                throw new OrderNotEditableException(order.getOrderCode(),
                        "A balance has already been collected at the counter, so the order can no longer be changed.");
            }
        }
    }

    /** Tells connected POS receptionists (and admins) the counter list changed. */
    private void publishCounterQueueChanged(OrderEntity order) {
        if (outboxEventPublisher != null && order.getSource() == OrderSource.STORE && order.getId() != null) {
            outboxEventPublisher.publishCounterQueueChanged(order.getId(), order.getOrderCode());
        }
    }

    /** Trims to empty string (for optional NOT-NULL address columns on a counter sale). */
    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    /** Address line for a counter sale: the given value, or a dash when none was captured. */
    private static String blankToDash(String value) {
        String trimmed = value == null ? "" : value.trim();
        return trimmed.isEmpty() ? "-" : trimmed;
    }

    /**
     * Tells connected Payment Verifier/admin sessions that a new payment is waiting,
     * so the Payment Queue refreshes by itself. This matters most for POS orders,
     * where the customer is waiting at the counter for the release.
     */
    private void publishPaymentAwaitingVerification(OrderEntity order) {
        if (outboxEventPublisher != null
                && order.getPaymentVerificationStatus() == PaymentVerificationStatus.PENDING) {
            outboxEventPublisher.publishPaymentVerificationChanged(
                    order.getId(), order.getOrderCode(), PaymentVerificationStatus.PENDING.name());
        }
    }

    /** Enqueues the admin "order needs approval" nudge for a newly punched pending order. */
    private void publishAwaitingApproval(OrderEntity order) {
        if (outboxEventPublisher != null
                && order.getOrderStatus() == OrderStatus.PENDING_ADMIN_APPROVAL) {
            outboxEventPublisher.publishOrderAwaitingApproval(
                    order.getId(), order.getOrderCode(), order.getCustomerName(),
                    order.getTotalAmount() == null ? "" : order.getTotalAmount().toPlainString());
        }
    }

    /**
     * Retained compatibility guard for the former V73 auto-approval setting.
     * Salesperson/portal orders now always require payment verification followed
     * by a separate manual ADMIN or ACCOUNTANT approval, so this method returns
     * before any automatic transition. Shopify imports use their own explicit
     * import-time approval flow and do not call this method.
     */
    private void maybeAutoApprove(OrderEntity order, PaymentCalculation calc) {
        // Manual ADMIN approval is mandatory for every salesperson/portal order,
        // even after Payment Verification marks the upfront payment genuine.
        // Shopify imports have their own explicit import-time approval flow and do
        // not call this method.
        if (order.getSource() == OrderSource.SALESPERSON) {
            return;
        }
        if (settingsService == null || labelService == null
                || orderWorkflowService == null || outboxEventPublisher == null) {
            return; // auto-approval not wired (unit tests) → leave pending
        }
        if (order.getOrderStatus() != OrderStatus.PENDING_ADMIN_APPROVAL) {
            return;
        }
        try {
            AppSettings settings = settingsService.getSettings();
            if (!settings.isAutoApproveEnabled()) {
                return;
            }
            java.math.BigDecimal maxAmount = settings.getAutoApproveMaxAmount();
            if (maxAmount == null || maxAmount.signum() <= 0) {
                return; // no threshold configured → nothing qualifies
            }
            // Fully prepaid only: a COD balance (remaining to collect on delivery)
            // always routes to manual approval.
            if (calc.paymentStatus() == PaymentStatus.COD || !calc.codAmount().isZero()) {
                return;
            }
            java.math.BigDecimal total =
                    order.getTotalAmount() == null ? java.math.BigDecimal.ZERO : order.getTotalAmount();
            if (total.compareTo(maxAmount) > 0) {
                return; // above the auto-approve ceiling
            }
            if (customerRisk(order.getCustomerMobile()) != CustomerRiskLevel.LOW) {
                return; // medium/high-risk customer → manual review
            }
            // Approve via the central workflow (authority + one history row + audit +
            // notification fan-out), then generate the internal label and enqueue the
            // ledger-post event — mirroring the admin/Shopify approve chain exactly.
            orderWorkflowService.applyTransition(order, OrderStatus.APPROVED,
                    Actor.user(SOURCE_AUTO_APPROVAL, Role.ADMIN, SOURCE_AUTO_APPROVAL));
            labelService.generateInternalLabelOnApproval(order, SOURCE_AUTO_APPROVAL);
            orderRepository.save(order);
            outboxEventPublisher.publishLedgerPost(LEDGER_SOURCE_ORDER, order.getId());
        } catch (RuntimeException e) {
            // Defensive: a failed auto-approval must never fail the order punch. The
            // order simply stays PENDING for manual approval.
            log.warn("Auto-approval skipped for order {}: {}", order.getOrderCode(), e.getMessage());
        }
    }

    /**
     * The customer's delivery-reliability risk from their order history, computed
     * with the pure {@link CustomerRiskCalculator} over all of their past orders
     * (unscoped — risk is a property of the customer, not of a salesperson). A
     * brand-new customer (no concluded deliveries) is {@link CustomerRiskLevel#LOW}.
     */
    private CustomerRiskLevel customerRisk(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            return CustomerRiskLevel.LOW;
        }
        long failed = 0;
        long delivered = 0;
        for (OrderEntity past : orderRepository.findByCustomerMobileOrderByCreatedAtDesc(mobile)) {
            OrderStatus status = past.getOrderStatus();
            if (AUTO_APPROVE_FAILED_STATUSES.contains(status)) {
                failed++;
            } else if (AUTO_APPROVE_DELIVERED_STATUSES.contains(status)) {
                delivered++;
            }
        }
        return CustomerRiskCalculator.assess(failed, delivered);
    }

    /** Concluded-delivery success statuses for the auto-approval risk gate. */
    private static final Set<OrderStatus> AUTO_APPROVE_DELIVERED_STATUSES =
            EnumSet.of(OrderStatus.DELIVERED, OrderStatus.COD_COLLECTED, OrderStatus.CLOSED);

    /** Concluded-delivery failure statuses for the auto-approval risk gate. */
    private static final Set<OrderStatus> AUTO_APPROVE_FAILED_STATUSES =
            EnumSet.of(OrderStatus.CUSTOMER_REJECTED, OrderStatus.DELIVERY_FAILED,
                    OrderStatus.RTO, OrderStatus.REDISPATCH);

    /**
     * Enqueues the QuikShipX create-and-confirm events for an order ONLY once it is
     * APPROVED, when the integration is enabled AND the order is not flagged for
     * in-house delivery (no-op otherwise).
     *
     * <p>This is the fix for the stale-data incident: an order used to be published
     * to QuikShipX on punch (while still {@code PENDING_ADMIN_APPROVAL} and freely
     * editable), so later salesperson/admin edits never reached the courier. It is
     * now published only at approval, by which point the order details are final.
     * A plain salesperson punch leaves the order {@code PENDING_ADMIN_APPROVAL}, so
     * nothing is sent here; the manual approve path ({@link AdminOrderService#approve})
     * publishes it, and an auto-approved order ({@link #maybeAutoApprove}) is already
     * {@code APPROVED} when it reaches here, so it publishes too.
     *
     * <p>CREATE and CONFIRM are enqueued together (CONFIRM chains to ALLOT); the
     * drainer runs CREATE→CONFIRM→ALLOT and CONFIRM/ALLOT retry safely until CREATE
     * has landed the shipper order id. An {@code IN_HOUSE} order never gets an
     * {@code OrderShipment} row and is invisible to the whole QuikShipX pipeline.
     */
    private void publishToQuikShipX(OrderEntity order) {
        if (outboxEventPublisher != null && quikShipXProperties != null
                && quikShipXProperties.isEnabled() && order.usesCourier()
                && order.getOrderStatus() == OrderStatus.APPROVED) {
            outboxEventPublisher.publishQuikShipXCreate(order.getId(), order.getOrderCode());
            outboxEventPublisher.publishQuikShipXConfirm(order.getId(), order.getOrderCode());
        }
    }

    /** Local/demo QuikShipX is fail-closed: courier orders become in-house instead. */
    private DeliveryMethod effectiveDeliveryMethod(DeliveryMethod requested) {
        if (requested == DeliveryMethod.QUIKSHIPX
                && quikShipXProperties != null
                && !quikShipXProperties.isEnabled()) {
            return DeliveryMethod.IN_HOUSE;
        }
        return requested;
    }

    /** Parses the optional delivery-method request field; blank/null defaults to QUIKSHIPX. */
    private static DeliveryMethod parseDeliveryMethod(String raw) {
        if (raw == null || raw.isBlank()) {
            return DeliveryMethod.QUIKSHIPX;
        }
        return DeliveryMethod.valueOf(raw.trim().toUpperCase(Locale.ROOT));
    }

    // --- Admin edit-order (correct salesperson-entered details) ------------

    /**
     * Statuses in which an order may still be edited by an admin: ONLY while it is
     * still {@code PENDING_ADMIN_APPROVAL}.
     *
     * <p>This window was narrowed (from also allowing {@code APPROVED}) as part of
     * the QuikShipX stale-data fix: an order is now published to QuikShipX at
     * approval, so once it is {@code APPROVED} the courier already holds its
     * details and a later edit here would re-introduce the exact desync we are
     * closing (QuikShipX has no update API). An admin that needs to change an
     * already-approved order must cancel it and create a corrected one. Editing is
     * therefore restricted to before approval, matching {@link #OWN_EDITABLE_STATUSES}.
     */
    private static final Set<OrderStatus> EDITABLE_STATUSES =
            EnumSet.of(OrderStatus.PENDING_ADMIN_APPROVAL);

    /**
     * Admin edit-order (Req: "As an Admin I should be able to update the order
     * details ... to correct what salesperson has added"). Re-prices the edited
     * line items through the same {@link OrderPricing} engine used at creation,
     * reconciles tracked-product stock against the quantity delta per product,
     * and overwrites the customer/shipping/lead-source/note/GSTIN/discount
     * fields. Rejected with {@link OrderNotEditableException} (409) once the
     * order has moved past {@link #EDITABLE_STATUSES} (label generated / packed /
     * dispatched, etc.) — the printed label, courier payload, and stock have
     * already been committed against the original details by then.
     *
     * <p>No status-history row is added: a field edit is orthogonal to a status
     * transition. The caller (controller) records an audit entry.
     */
    @Transactional
    public OrderResponse updateOrder(Long id, UpdateOrderRequest request, AuthPrincipal admin) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        requireNotShopifyManaged(order);
        requireNoCounterCollection(order);
        if (!EDITABLE_STATUSES.contains(order.getOrderStatus())) {
            throw new OrderNotEditableException(order.getOrderCode(), order.getOrderStatus());
        }

        String diff = applyEditedFields(order, request, admin.userId());

        OrderEntity saved = orderRepository.save(order);
        auditOrderEdit(saved, diff, admin, "Edited");
        return OrderResponse.from(saved);
    }

    /**
     * Statuses in which an upfront-payment correction is no longer safe because
     * delivery, return, cancellation, or rejection bookkeeping has already
     * settled or invalidated the original payment state.
     */
    private static final Set<OrderStatus> PAYMENT_CORRECTION_BLOCKED_STATUSES = EnumSet.of(
            OrderStatus.DELIVERED, OrderStatus.COD_COLLECTED, OrderStatus.CLOSED,
            OrderStatus.RTO, OrderStatus.REDISPATCH, OrderStatus.CANCELLED,
            OrderStatus.REJECTED, OrderStatus.PAYMENT_REJECTED);

    /**
     * ADMIN-only correction of an order's upfront payment snapshot. This is
     * deliberately separate from the general order edit: customer/items edits
     * must stop before approval, while this narrow correction is needed when an
     * admin discovers that the payment method, receiving account, or amount was
     * selected incorrectly after approval.
     *
     * <p>The current payment row and order-level derived amounts are replaced,
     * the verification decision is reset for a positive correction, an immutable
     * before/after row is stored, and a ledger delta is queued when the amount
     * changed. Corrections are blocked after delivery/return/cancellation or
     * once settlement evidence exists, because changing the source would make
     * those records unreliable.
     */
    @Transactional
    public OrderResponse correctPayment(Long id, CorrectPaymentRequest request, AuthPrincipal admin) {
        if (request == null) {
            throw new ValidationException("Payment correction details are required.");
        }
        if (paymentCorrectionRepository == null) {
            throw new IllegalStateException("Payment correction persistence is not available.");
        }

        OrderEntity order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        requireNotShopifyManaged(order);
        requireNoCounterCollection(order);
        if (PAYMENT_CORRECTION_BLOCKED_STATUSES.contains(order.getOrderStatus())) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "Payment details cannot be corrected after the order has been delivered, returned, cancelled, or rejected.");
        }

        OrderPayment currentPayment = order.getPayments().stream().findFirst().orElse(null);
        if (currentPayment != null && currentPayment.getId() != null
                && settlementAllocationRepository != null) {
            String targetKey = SettlementAllocation.canonicalKey(
                    SettlementTargetType.ORDER_PAYMENT, null, currentPayment.getId(), null);
            BigDecimal allocated = settlementAllocationRepository.sumByTargetKey(targetKey);
            if (allocated != null && allocated.signum() > 0) {
                throw new ValidationException("Payment details cannot be corrected after this payment has been reconciled in Settlement Center.");
            }
        }
        if (receivableRepository != null && order.getId() != null
                && !receivableRepository.findByOrderIdAndType(order.getId(), ReceivableType.COD_RECEIVABLE).isEmpty()) {
            throw new ValidationException("Payment details cannot be corrected after on-delivery collection has been recorded.");
        }

        BigDecimal oldAmount = order.getAmountReceived() == null ? BigDecimal.ZERO : order.getAmountReceived();
        String oldMethod = currentPayment == null ? null : currentPayment.getPaymentMethod();
        Long oldAccountId = currentPayment == null ? null : currentPayment.getBankAccountId();
        String oldAccountName = currentPayment == null ? null : currentPayment.getBankAccountNameSnapshot();
        String oldAccountMasked = currentPayment == null ? null : currentPayment.getBankAccountMaskedSnapshot();
        String oldUtr = currentPayment == null ? null : currentPayment.getUtr();

        PaymentCalculation calc = PaymentCalculator.classify(
                Money.of(order.getTotalAmount()), Money.of(request.amountReceived()));
        PaymentCapture capture = calc.amountReceived().isZero()
                ? PaymentCapture.none()
                : resolvePaymentCapture(request.paymentMethod(), request.paymentAccountId(), request.paymentUtr(),
                        calc.amountReceived().toBigDecimal(), order.getId());

        order.applyAmounts(
                calc.totalAmount().toBigDecimal(),
                calc.amountReceived().toBigDecimal(),
                calc.remainingAmount().toBigDecimal(),
                calc.codAmount().toBigDecimal(),
                calc.paymentStatus());
        order.setCustomerOutstanding(calc.codAmount().toBigDecimal());

        if (calc.amountReceived().isZero()) {
            if (currentPayment != null) {
                currentPayment.clearCapture();
            }
            order.clearPaymentVerification();
        } else {
            String screenshotKey = currentPayment != null
                    ? currentPayment.getScreenshotKey() : order.getPaymentScreenshotKey();
            if (currentPayment == null) {
                order.addPayment(new OrderPayment(
                        calc.amountReceived().toBigDecimal(), screenshotKey,
                        capture.method(), capture.accountId(), capture.accountName(),
                        capture.accountMasked(), capture.utr()));
            } else {
                currentPayment.replaceCapture(
                        calc.amountReceived().toBigDecimal(), capture.method(), capture.accountId(),
                        capture.accountName(), capture.accountMasked(), capture.utr());
            }
            // Any amount or destination correction must be reviewed again by the
            // payment verifier, while the order lifecycle status stays unchanged.
            order.markPaymentPendingVerification();
        }

        String correctionReason = trimToNull(request.reason());
        if (correctionReason == null) {
            throw new ValidationException("A reason is required for a payment correction.");
        }

        PaymentCorrection correction = new PaymentCorrection(
                order.getId(), oldAmount, calc.amountReceived().toBigDecimal(), oldMethod,
                calc.amountReceived().isZero() ? null : capture.method(), oldAccountId,
                calc.amountReceived().isZero() ? null : capture.accountId(), oldAccountName,
                calc.amountReceived().isZero() ? null : capture.accountName(), oldAccountMasked,
                calc.amountReceived().isZero() ? null : capture.accountMasked(), oldUtr,
                calc.amountReceived().isZero() ? null : capture.utr(), correctionReason,
                admin == null ? null : admin.userId(), admin == null ? null : admin.username());

        OrderEntity saved = orderRepository.save(order);
        PaymentCorrection savedCorrection = paymentCorrectionRepository.save(correction);
        queueReceiptLedgerAdjustment(saved, savedCorrection);

        String summary = "Corrected payment for order " + saved.getOrderCode()
                + ": amount received " + oldAmount + " → " + calc.amountReceived().toBigDecimal()
                + "; method " + valueOrNone(oldMethod) + " → "
                + valueOrNone(savedCorrection.getCorrectedPaymentMethod())
                + "; receiving account " + accountSummary(oldAccountName, oldAccountMasked)
                + " → " + accountSummary(savedCorrection.getCorrectedBankAccountNameSnapshot(),
                        savedCorrection.getCorrectedBankAccountMaskedSnapshot())
                + "; reason: " + savedCorrection.getReason();
        if (auditService != null) {
            auditService.record(admin == null ? null : admin.userId(), admin == null ? null : admin.username(),
                    AuditActions.ORDER_PAYMENT_CORRECTED, AuditActions.ENTITY_ORDER,
                    String.valueOf(saved.getId()), summary);
        }
        return OrderResponse.from(saved);
    }

    /**
     * Coordinates the original PAYMENT ledger outbox event with the correction:
     * a not-yet-posted receipt must consume the corrected order amount, while an
     * already-posted receipt needs only the delta journal. A pending receipt that
     * is corrected to zero is skipped so it cannot create a zero-value voucher.
     */
    private void queueReceiptLedgerAdjustment(OrderEntity order, PaymentCorrection correction) {
        if (outboxEventRepository == null || outboxEventPublisher == null || order.getId() == null) {
            return;
        }
        // A POS order that is still held has posted nothing to the ledger: its single sales
        // voucher is written when the sale completes, from the final amounts. A receipt or a
        // delta now would book the same cash twice.
        if (order.getSource() == OrderSource.STORE
                && order.getOrderStatus() == OrderStatus.PENDING_ADMIN_APPROVAL) {
            return;
        }
        boolean receiptEventExists = false;
        boolean receiptAlreadyPosted = false;
        List<OutboxEvent> events = outboxEventRepository.findByAggregateTypeAndAggregateIdAndEventType(
                OutboxEvent.AGGREGATE_LEDGER_SOURCE, order.getId(), OutboxEvent.EVENT_LEDGER_POST);
        for (OutboxEvent event : events) {
            Object sourceType = event.getPayload() == null ? null : event.getPayload().get("sourceType");
            if (!"PAYMENT".equals(String.valueOf(sourceType))) {
                continue;
            }
            receiptEventExists = true;
            if (OutboxEvent.STATUS_SENT.equals(event.getStatus())) {
                receiptAlreadyPosted = true;
            } else if (order.getAmountReceived().signum() == 0) {
                event.markSkipped("Superseded by an ADMIN payment correction to zero.");
                outboxEventRepository.save(event);
            } else if (OutboxEvent.STATUS_FAILED.equals(event.getStatus())) {
                event.requeue();
                outboxEventRepository.save(event);
            }
        }

        if (receiptAlreadyPosted) {
            if (correction.getAmountDelta().signum() != 0) {
                outboxEventPublisher.publishLedgerPost(LEDGER_SOURCE_PAYMENT_CORRECTION, correction.getId());
            }
            return;
        }
        if (!receiptEventExists && order.getAmountReceived().signum() > 0) {
            // There was no receipt source yet (for example a corrected order whose
            // first verification event was never enqueued), so post the current
            // amount as a normal PAYMENT source rather than as a delta.
            outboxEventPublisher.publishLedgerPost("PAYMENT", order.getId());
        }
    }

    private static final Set<OrderStatus> CREATED_DATE_CORRECTABLE_STATUSES =
            EnumSet.of(OrderStatus.PENDING_ADMIN_APPROVAL, OrderStatus.APPROVED);

    /**
     * ADMIN-only correction of the calendar date on which an order was punched.
     * The original time-of-day is preserved in IST. Posted ORDER/PAYMENT vouchers
     * are corrected through reversal plus exact-line reposting; independent delivery,
     * refund, settlement, invoice, and filed-period artifacts remain blocked.
     */
    @Transactional
    public OrderResponse correctCreatedAt(Long id, CorrectCreatedDateRequest request, AuthPrincipal admin) {
        if (request == null || request.correctedDate() == null) {
            throw new ValidationException("A corrected order date is required.");
        }
        if (orderCreatedAtCorrectionRepository == null || voucherRepository == null
                || sourcePostingLogRepository == null || returnFilingRepository == null) {
            throw new IllegalStateException("Order-date correction safeguards are not available.");
        }

        OrderEntity order = orderRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        requireNotShopifyManaged(order);
        if (!CREATED_DATE_CORRECTABLE_STATUSES.contains(order.getOrderStatus())) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "The punched date can only be corrected before fulfilment starts.");
        }
        if (order.getCreatedAt() == null) {
            throw new ValidationException("This order has no punched date to correct.");
        }
        String reason = trimToNull(request.reason());
        if (reason == null) {
            throw new ValidationException("A reason is required for an order-date correction.");
        }

        LocalDate oldDate = order.getCreatedAt().toLocalDate();
        LocalDate correctedDate = request.correctedDate();
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        if (correctedDate.isAfter(today)) {
            throw new ValidationException("The punched date cannot be in the future.");
        }
        if (correctedDate.isBefore(LocalDate.of(2020, 1, 1))) {
            throw new ValidationException("The punched date must be on or after 01 Jan 2020.");
        }
        if (oldDate.equals(correctedDate)) {
            throw new ValidationException("The corrected date is the same as the current punched date.");
        }

        requireNoDateCorrectionArtifacts(order);
        requireOpenReturnPeriods(order.getOrderCode(), oldDate, correctedDate);
        requireNoSameDayDuplicateAfterDateCorrection(order, correctedDate);

        LocalDateTime previous = order.getCreatedAt();
        LocalDateTime corrected = LocalDateTime.of(correctedDate, previous.toLocalTime());
        if (orderDateLedgerCorrectionService == null) {
            throw new IllegalStateException("Order-date accounting correction is not available.");
        }
        OrderCreatedAtCorrection correction = orderCreatedAtCorrectionRepository.saveAndFlush(
                new OrderCreatedAtCorrection(order.getId(), previous, corrected, reason,
                        admin == null ? null : admin.userId(), admin == null ? null : admin.username()));
        orderDateLedgerCorrectionService.correct(correction, oldDate, correctedDate);
        if (entityManager == null) {
            // Legacy unit constructors have no persistence context; preserve the
            // in-memory behavior for those tests while production uses the safe
            // native update below.
            order.correctCreatedAt(corrected);
            orderRepository.save(order);
        } else {
            int updated = orderRepository.updateCreatedAt(order.getId(), corrected);
            if (updated != 1) {
                throw new ValidationException("The order date could not be corrected because the order changed.");
            }
            entityManager.refresh(order);
        }
        OrderEntity saved = order;
        if (auditService != null) {
            auditService.record(admin == null ? null : admin.userId(), admin == null ? null : admin.username(),
                    AuditActions.ORDER_CREATED_AT_CORRECTED, AuditActions.ENTITY_ORDER,
                    String.valueOf(saved.getId()),
                    "Corrected punched date for order " + saved.getOrderCode()
                            + ": " + previous + " → " + corrected + " (IST); reason: " + reason);
        }
        return OrderResponse.from(saved).withCreatedAtCorrected(true);
    }

    /** Refuses mutation after independent operational/accounting artifacts; ORDER/PAYMENT are re-dated by the ledger coordinator. */
    private void requireNoDateCorrectionArtifacts(OrderEntity order) {
        if (order.getInvoiceNumber() != null && !order.getInvoiceNumber().isBlank()) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "The punched date cannot be corrected after an invoice has been generated.");
        }
        if (orderShipmentRepository != null && orderShipmentRepository.findByOrderId(order.getId()).isPresent()) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "The punched date cannot be corrected after a courier shipment has been created.");
        }
        if (courierRecordRepository != null && courierRecordRepository.findByOrderId(order.getId()).isPresent()) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "The punched date cannot be corrected after courier details have been recorded.");
        }
        if (receivableRepository != null) {
            if (!receivableRepository.findByOrderIdAndType(order.getId(), ReceivableType.COD_RECEIVABLE).isEmpty()
                    || !receivableRepository.findByOrderIdAndType(order.getId(), ReceivableType.CLAIM_RECEIVABLE).isEmpty()) {
                throw new OrderNotEditableException(order.getOrderCode(),
                        "The punched date cannot be corrected after delivery or claim receivables exist.");
            }
        }
        OrderPayment payment = order.getPayments().stream().findFirst().orElse(null);
        if (payment != null && payment.getId() != null && settlementAllocationRepository != null) {
            String targetKey = SettlementAllocation.canonicalKey(
                    SettlementTargetType.ORDER_PAYMENT, null, payment.getId(), null);
            BigDecimal allocated = settlementAllocationRepository.sumByTargetKey(targetKey);
            if (allocated != null && allocated.signum() > 0) {
                throw new OrderNotEditableException(order.getOrderCode(),
                        "The punched date cannot be corrected after the payment has been reconciled.");
            }
        }

        // ORDER and PAYMENT vouchers are handled by OrderDateLedgerCorrectionService
        // through reversal + exact-line reposting. Independent business-date sources
        // remain blockers because their dates come from delivery/refund/correction events.
        for (String source : List.of("ORDER_DELIVERY", "PAYMENT_CORRECTION", "RETURN_REFUND")) {
            if (voucherRepository.findBySourceTypeAndSourceId(source, order.getId()).isPresent()
                    || sourcePostingLogRepository.existsBySourceTypeAndSourceId(source, order.getId())) {
                throw new OrderNotEditableException(order.getOrderCode(),
                        "The punched date cannot be corrected after accounting entries have been posted.");
            }
        }
        if (outboxEventRepository != null) {
            for (OutboxEvent event : outboxEventRepository.findByAggregateTypeAndAggregateIdAndEventType(
                    OutboxEvent.AGGREGATE_LEDGER_SOURCE, order.getId(), OutboxEvent.EVENT_LEDGER_POST)) {
                Object sourceType = event.getPayload() == null ? null : event.getPayload().get("sourceType");
                if (sourceType == null || OutboxEvent.STATUS_SKIPPED.equals(event.getStatus())) {
                    continue;
                }
                if (("ORDER".equals(String.valueOf(sourceType))
                        || "PAYMENT".equals(String.valueOf(sourceType)))
                        && OutboxEvent.STATUS_SENT.equals(event.getStatus())) {
                    // A posted ORDER/PAYMENT source is handled by reversal/repost.
                    continue;
                }
                throw new OrderNotEditableException(order.getOrderCode(),
                        "The punched date cannot be corrected while accounting is queued for this order.");
            }
        }
    }

    /** Both GSTR-1 and GSTR-3B periods must remain open for a date correction. */
    private void requireOpenReturnPeriods(String orderCode, LocalDate... dates) {
        for (LocalDate date : dates) {
            for (ReturnType type : ReturnType.values()) {
                boolean filed = returnFilingRepository
                        .findByPeriodYearAndPeriodMonthAndReturnType(date.getYear(), date.getMonthValue(), type)
                        .map(filing -> filing.getStatus() == FilingStatus.FILED)
                        .orElse(false);
                if (filed) {
                    throw new OrderNotEditableException(
                            orderCode, "The punched date cannot be moved into or out of a filed "
                                    + type.name() + " period (" + date.getYear() + "-"
                                    + String.format(Locale.ROOT, "%02d", date.getMonthValue()) + ").");
                }
            }
        }
    }

    /** A date move must not create a same-customer/same-product duplicate on the target day. */
    private void requireNoSameDayDuplicateAfterDateCorrection(OrderEntity order, LocalDate correctedDate) {
        if (order.getCustomerMobile() == null || order.getCustomerMobile().isBlank()) {
            return;
        }
        Set<Long> productIds = order.getLineItems().stream()
                .map(OrderLineItem::getProductId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (productIds.isEmpty()) {
            return;
        }
        LocalDateTime from = correctedDate.atStartOfDay();
        LocalDateTime to = correctedDate.plusDays(1).atStartOfDay();
        for (OrderEntity existing : orderRepository.findActiveByCustomerMobileInWindowExcludingId(
                order.getCustomerMobile(), from, to, order.getId())) {
            String repeated = firstRepeatedProductName(existing, productIds);
            if (repeated != null) {
                throw new ValidationException("The corrected date would create a same-day duplicate for product \""
                        + repeated + "\" on order " + existing.getOrderCode() + ".");
            }
        }
    }

    private static String valueOrNone(String value) {
        return value == null || value.isBlank() ? "none" : value;
    }

    private static String accountSummary(String name, String masked) {
        if ((name == null || name.isBlank()) && (masked == null || masked.isBlank())) {
            return "none";
        }
        if (masked == null || masked.isBlank()) {
            return valueOrNone(name);
        }
        return valueOrNone(name) + " (" + masked + ")";
    }

    /**
     * Guards against ANY manual edit of a Shopify-imported order (Shopify
     * integration): a Shopify order's details + workflow are driven automatically
     * by the store's webhooks, so letting staff change the amount/items here would
     * desync it from the source of truth (and could set a wrong order amount).
     * Applies to old and new Shopify orders alike since it keys off the persisted
     * {@code source} column. Rejected with a 409 {@link OrderNotEditableException}
     * (a distinct, clear message) leaving the order unchanged.
     */
    private void requireNotShopifyManaged(OrderEntity order) {
        if (order.getSource() == OrderSource.SHOPIFY) {
            throw new OrderNotEditableException(order.getOrderCode(),
                    "It is a Shopify order — its details and status are managed automatically "
                            + "from Shopify and cannot be edited here.");
        }
    }

    /**
     * Statuses in which the creating salesperson / team lead may edit their OWN
     * order (own-pending-edit feature). Restricted to before approval: once an
     * admin has approved it, only an admin may edit (via {@link #updateOrder}),
     * so a salesperson can't silently change an approved order.
     */
    private static final Set<OrderStatus> OWN_EDITABLE_STATUSES =
            EnumSet.of(OrderStatus.PENDING_ADMIN_APPROVAL);

    /**
     * Edit of an order by the person who punched it (own-pending-edit feature):
     * a salesperson / team lead corrects the customer / shipping / line-item /
     * lead-source / note / GSTIN / discount details of their OWN order while it is
     * still {@code Pending_Admin_Approval} (a change may come from the customer or
     * the agent before an admin reviews it). Payment capture is not editable here.
     *
     * <p>Own-order scoped via {@link #loadScoped} (a salesperson sees only their
     * own order, a team lead their team's — anything else is a 404). Rejected with
     * a {@link ValidationException} (400) once the order has left
     * {@code Pending_Admin_Approval} (approved / in fulfilment), directing the user
     * to an admin. Records a field-level ORDER_UPDATED audit entry (who/what/when).
     */
    @Transactional
    public OrderResponse updateOwnOrder(Long id, UpdateOrderRequest request, AuthPrincipal actor) {
        OrderEntity order = loadScoped(id, actor);
        requireNotShopifyManaged(order);
        requireNoCounterCollection(order);
        if (!OWN_EDITABLE_STATUSES.contains(order.getOrderStatus())) {
            throw new ValidationException("Order " + order.getOrderCode()
                    + " can no longer be edited because it is no longer awaiting approval."
                    + " Ask an admin to make changes.");
        }

        requirePortalPaymentMethodAllowed(request.paymentMethod(), actor);
        String diff = applyEditedFields(order, request, actor.userId());

        OrderEntity saved = orderRepository.save(order);
        auditOrderEdit(saved, diff, actor, "Edited");
        return OrderResponse.from(saved);
    }

    /**
     * Statuses from which a salesperson (or admin) may rework a REJECTED order
     * back into the approval queue (rejection-status rework feature).
     */
    private static final Set<OrderStatus> RESUBMITTABLE_STATUSES =
            EnumSet.of(OrderStatus.REJECTED, OrderStatus.PAYMENT_REJECTED);

    /** Source recorded on the resubmit status-history row. */
    private static final String SOURCE_RESUBMIT = "SALESPERSON";

    /**
     * Reworks a rejected order back into the approval queue (rejection-status
     * rework feature): the creating salesperson (or an admin) fixes the flagged
     * details and resubmits, moving the order
     * {@code REJECTED | PAYMENT_REJECTED → PENDING_ADMIN_APPROVAL}.
     *
     * <p>Own-order scoped via {@link #loadScoped} (a salesperson can only resubmit
     * an order they created; anything else is a 404). Rejected with a
     * {@link ValidationException} (400) when the order is not in a resubmittable
     * status. On success it: re-applies the edited customer/shipping/line/discount
     * details (re-priced + stock-reconciled exactly like an edit), clears the
     * rejection category + note, resets a prepaid order's payment verification to
     * PENDING (so the payment is re-checked), transitions to
     * {@code PENDING_ADMIN_APPROVAL} through the central workflow (authority +
     * one history row + audit + notification fan-out), and re-fires the admin
     * "awaiting approval" nudge.
     */
    @Transactional
    public OrderResponse resubmit(Long id, UpdateOrderRequest request, AuthPrincipal actor) {
        OrderEntity order = loadScoped(id, actor);
        requireNotShopifyManaged(order);
        requireNoCounterCollection(order);
        if (!RESUBMITTABLE_STATUSES.contains(order.getOrderStatus())) {
            throw new ValidationException("Order " + order.getOrderCode()
                    + " is not rejected, so it cannot be resubmitted for approval.");
        }
        if (orderWorkflowService == null) {
            // Defensive: the full (Spring) constructor always supplies the workflow.
            throw new IllegalStateException("Workflow service is required to resubmit an order.");
        }

        // Re-apply the corrected details (same re-price + stock reconcile as an edit).
        requirePortalPaymentMethodAllowed(request.paymentMethod(), actor);
        String diff = applyEditedFields(order, request, actor.userId());

        // Clear the rejection so the reworked order carries no stale reason.
        order.setRejectReason(null, null);

        // Re-enter payment verification exactly once for a prepaid/partial order.
        // Rejecting (admin) or payment-rejecting an order clears its verification
        // state (clearPaymentVerification), so the order is no longer in the
        // payment panel; resubmitting a non-COD order re-marks it PENDING so the
        // verifier re-checks the (possibly corrected) payment — a single fresh
        // request, never a duplicate.
        if (order.getPaymentStatus() != PaymentStatus.COD) {
            order.markPaymentPendingVerification();
        }

        // Transition back to the approval queue through the central workflow so the
        // authority check, single history row, audit, and notification fan-out all
        // apply. The acting salesperson/admin is recorded as the actor.
        orderWorkflowService.applyTransition(
                order, OrderStatus.PENDING_ADMIN_APPROVAL, Actor.user(actor, SOURCE_RESUBMIT));

        OrderEntity saved = orderRepository.save(order);
        // Record what the salesperson changed while reworking (audit trail). The
        // workflow already audited the status transition; this adds the field diff.
        auditOrderEdit(saved, diff, actor, "Resubmitted");
        // Re-nudge admins that an order is (again) awaiting approval.
        publishAwaitingApproval(saved);
        return OrderResponse.from(saved);
    }

    /**
     * Shared field-apply used by both {@link #updateOrder} and {@link #resubmit}:
     * validates + re-prices the edited line items through {@link OrderPricing},
     * reconciles tracked-product stock against the previously-committed quantities,
     * and overwrites the customer / shipping / lead-source / note / GSTIN /
     * discount fields and amounts on the order. Does NOT save or change status.
     */
    private String applyEditedFields(OrderEntity order, UpdateOrderRequest request, Long actorUserId) {
        OrderCreationValidator.validateLeadSourceNote(request.leadSourceNote());

        // Snapshot the old field values BEFORE mutating so we can build a concise
        // "what changed" diff for the audit trail (who/what/when).
        Map<String, String> before = OrderEditDiff.snapshot(order);

        // Snapshot the quantity previously committed per tracked product so the
        // stock ledger can be reconciled to the new lines below (stock was
        // reserved against the ORIGINAL items when the order was first created).
        Map<Long, Integer> previousQuantities = new LinkedHashMap<>();
        for (OrderLineItem existing : order.getLineItems()) {
            if (existing.getProductId() != null) {
                previousQuantities.merge(existing.getProductId(), existing.getQuantity(), Integer::sum);
            }
        }

        List<PricedLine> priced = priceLines(request.items());

        OrderPricing.DiscountSpec discountSpec = OrderPricing.DiscountSpec.of(
                DiscountType.from(request.discountType()), request.discountValue());
        OrderPricing.PricedOrder pricedOrder = OrderPricing.compute(toPricingLines(priced), discountSpec);
        Money total = Money.of(pricedOrder.total());
        requirePositiveTotal(total);

        // Payment: use the corrected amount received when the request supplies one
        // (a rework may fix the amount), else keep what was already received. Then
        // re-classify against the (possibly re-priced) total so remaining/COD stay
        // correct. A sub-rupee overage from rounding is absorbed, as at creation.
        Money received = request.amountReceived() != null
                ? Money.of(request.amountReceived())
                : Money.of(order.getAmountReceived());
        Money overage = received.subtract(total);
        if (overage.compareTo(Money.ZERO) > 0 && overage.compareTo(Money.of(1L)) < 0) {
            received = total;
        }
        PaymentCalculation calc = PaymentCalculator.classify(total, received);

        String buyerGstin = trimToNull(request.buyerGstin());
        if (buyerGstin != null && !Gstin.isValid(buyerGstin)) {
            throw new ValidationException(
                    "buyerGstin must be a valid 15-character GSTIN "
                            + "(2-digit state code, 10-character PAN, 1 entity digit, the letter Z, "
                            + "and 1 checksum character).");
        }

        // Reconcile tracked-product stock: for each product touched by either the
        // old or new lines, apply the signed delta (old qty − new qty) so on-hand
        // reflects exactly the new lines, rejecting when a tracked product lacks
        // enough stock to cover an increase.
        reconcileStockForEdit(previousQuantities, priced, order.getOrderCode(), actorUserId);

        // Resolve the address for the order's destination (India vs Outside India,
        // V67): an international order (country set & != India) keeps the free-text
        // addressLine with empty city/state/postalCode; a domestic order requires
        // the structured city/state/6-digit pincode. Same rule as order creation.
        ResolvedAddress addr = resolveAddress(request.addressLine(), request.city(),
                request.state(), request.postalCode(), request.country());

        order.setCustomerName(request.customerName());
        order.setCustomerMobile(request.customerMobile());
        order.setAlternateMobile(trimToNull(request.alternateMobile()));
        order.setCustomerEmail(request.customerEmail());
        order.setAddressLine(addr.addressLine());
        order.setCity(addr.city());
        order.setState(addr.state());
        order.setPostalCode(addr.postalCode());
        order.setCountry(addr.country());
        order.setLeadSource(request.leadSource());
        order.setLeadSourceNote(request.leadSourceNote());
        order.setNotes(trimToNull(request.notes()));
        order.setBuyerGstin(buyerGstin);

        order.replaceLineItems(priced.stream().map(PricedLine::toEntity).toList());

        order.applyAmounts(
                calc.totalAmount().toBigDecimal(),
                calc.amountReceived().toBigDecimal(),
                calc.remainingAmount().toBigDecimal(),
                calc.codAmount().toBigDecimal(),
                calc.paymentStatus());
        order.setCustomerOutstanding(calc.codAmount().toBigDecimal());

        DiscountType discountType = discountSpec.type();
        order.applyOrderDiscount(
                discountType == DiscountType.NONE ? null : discountType.name(),
                discountType == DiscountType.NONE ? null : discountSpec.value(),
                pricedOrder.discount());

        // Attach a NEW payment proof when the rework supplied one (fix for the
        // bug where a screenshot added on a rejected-order resubmit was dropped):
        // the newest proof becomes the primary (so the re-review + legacy viewers
        // surface the fresh one), while older proofs stay in the list as history.
        // A new primary proof is also recorded on the payment row for consistency.
        List<String> newScreenshotKeys = editScreenshotKeys(request);
        PaymentCapture paymentCapture = PaymentCapture.none();
        if (request.paymentMethod() != null || request.paymentAccountId() != null || request.paymentUtr() != null) {
            paymentCapture = resolvePaymentCapture(request.paymentMethod(), request.paymentAccountId(), request.paymentUtr(),
                    calc.amountReceived().toBigDecimal(), order.getId());
        }
        if (!newScreenshotKeys.isEmpty()) {
            for (int i = 0; i < newScreenshotKeys.size(); i++) {
                String key = newScreenshotKeys.get(i);
                if (i == 0) {
                    order.addPaymentScreenshotAsPrimary(key, screenshotHash(key));
                } else {
                    order.addPaymentScreenshot(key, null, null, null, screenshotHash(key));
                }
            }
            if (!calc.amountReceived().isZero()) {
                order.addPayment(new OrderPayment(
                        calc.amountReceived().toBigDecimal(), newScreenshotKeys.get(0),
                        paymentCapture.method(), paymentCapture.accountId(), paymentCapture.accountName(),
                        paymentCapture.accountMasked(), paymentCapture.utr()));
            }
            // The payment proof changed on this edit — a non-COD order's payment
            // must be re-verified against the new screenshot/amount. Re-mark it
            // PENDING unless it is already PENDING (so it re-enters the payment
            // panel exactly once; resubmit also handles the rejected-order case).
            if (calc.paymentStatus() != PaymentStatus.COD
                    && order.getPaymentVerificationStatus() != PaymentVerificationStatus.PENDING) {
                order.markPaymentPendingVerification();
            }
        }

        // Build the field-level diff from the before/after snapshots (audit trail).
        return OrderEditDiff.diff(before, OrderEditDiff.snapshot(order));
    }

    /**
     * The ordered set of NEW payment-proof keys supplied on an edit/resubmit:
     * the primary {@code paymentScreenshotKey} followed by any extras, de-duped.
     * Empty when the request carries no new proof (a plain field edit).
     */
    private static List<String> editScreenshotKeys(UpdateOrderRequest request) {
        return OrderPaymentProofs.keysOf(request.paymentScreenshotKey(), request.paymentScreenshotKeys());
    }

    /**
     * Records the field-level ORDER_UPDATED audit entry for an edit/resubmit,
     * naming who changed what. No-op when the audit service is absent (legacy
     * tests) or nothing actually changed. Best-effort — never blocks the edit.
     */
    private void auditOrderEdit(OrderEntity order, String diff, AuthPrincipal actor, String context) {
        if (auditService == null || diff == null || diff.isBlank()) {
            return;
        }
        String summary = context + " order " + order.getOrderCode() + " — " + diff;
        auditService.record(
                actor == null ? null : actor.userId(),
                actor == null ? null : actor.username(),
                AuditActions.ORDER_UPDATED, AuditActions.ENTITY_ORDER,
                String.valueOf(order.getId()), summary);
    }

    /**
     * Applies the signed per-product stock delta needed to move from the
     * previously-committed quantities to the newly-priced lines (edit-order):
     * a product ordered MORE now records an additional SALE decrement; a
     * product ordered LESS (or removed) returns the difference via
     * {@link StockService#adjust}. Untracked products are skipped (mirrors
     * {@link StockService#recordSale}). Only tracked products actually change
     * on-hand quantity; the ledger reason names the order code.
     */
    private void reconcileStockForEdit(Map<Long, Integer> previousQuantities,
                                       List<PricedLine> priced, String orderCode, Long userId) {
        Map<Long, Integer> newQuantities = new LinkedHashMap<>();
        Map<Long, Product> productsById = new LinkedHashMap<>();
        for (PricedLine line : priced) {
            Long productId = line.product().getId();
            newQuantities.merge(productId, line.quantity(), Integer::sum);
            productsById.put(productId, line.product());
        }
        for (Long productId : previousQuantities.keySet()) {
            productsById.computeIfAbsent(productId, this::requireProduct);
        }

        String reason = "Order " + orderCode + " (edited)";
        for (Map.Entry<Long, Product> entry : productsById.entrySet()) {
            Product product = entry.getValue();
            if (!product.isTrackInventory()) {
                continue;
            }
            int before = previousQuantities.getOrDefault(entry.getKey(), 0);
            int after = newQuantities.getOrDefault(entry.getKey(), 0);
            int delta = before - after; // +delta returns stock, -delta consumes more stock
            if (delta == 0) {
                continue;
            }
            StockMovementType type = delta > 0 ? StockMovementType.RETURN : StockMovementType.ADJUSTMENT;
            stockService.adjust(entry.getKey(), delta, type, reason, userId);
        }
    }

    // --- Payment screenshot upload (two-step) -------------------------------

    /**
     * Stores an uploaded payment screenshot and returns its storage key, to be
     * referenced by a subsequent {@code POST /api/orders} (Req 7.6, 7.11).
     */
    public String storePaymentScreenshot(String originalFilename, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            throw new ValidationException("The payment screenshot file is empty.");
        }
        return storageService.store("payments", originalFilename, contentType, content).key();
    }

    /**
     * SHA-256 (hex) of the stored payment proof's bytes, for duplicate detection
     * (V72). Best-effort: returns {@code null} when storage is unavailable, the
     * object can't be loaded, or hashing fails — a missing hash simply means the
     * proof is never flagged as a duplicate.
     */
    private String screenshotHash(String storageKey) {
        if (storageService == null || storageKey == null || storageKey.isBlank()) {
            return null;
        }
        try {
            return storageService.load(storageKey)
                    .map(obj -> OrderPaymentProofs.sha256Hex(obj.content()))
                    .orElse(null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // --- Search and duplicate detection (Req 22) ----------------------------

    /**
     * Role-scoped order search over name / mobile / order code / id / AWB
     * (Req 22.1, 5.5). A salesperson sees only their own orders; admins and
     * accountants see all.
     */
    @Transactional(readOnly = true)
    public List<OrderSummaryResponse> search(String term, AuthPrincipal actor) {
        String trimmed = (term == null || term.isBlank()) ? null : term.trim();
        Optional<List<Long>> scope = scopeResolver.creatorScope(actor);
        if (scope.isPresent() && scope.get().isEmpty()) {
            // Scoped to nothing (e.g. a team lead with no assigned salespeople).
            return List.of();
        }
        // One capped query for every scope shape: unscoped (admin / accountant), a single
        // creator (salesperson) or a creator set (team lead). This used to load the whole
        // orders table for an unscoped caller; it now returns the newest SEARCH_RESULT_LIMIT.
        boolean anyCreator = scope.isEmpty();
        List<Long> creatorIds = anyCreator ? List.of(-1L) : scope.get();
        List<OrderEntity> results = orderRepository.searchRecent(
                trimmed == null ? "" : trimmed, trimmed != null, anyCreator, creatorIds, SEARCH_RESULT_LIMIT);
        return results.stream().map(OrderSummaryResponse::from).toList();
    }

    /** Most orders {@link #search} returns; the endpoint is a quick lookup, not an export. */
    static final int SEARCH_RESULT_LIMIT = 200;

    /**
     * IST is the business day boundary used for same-day duplicate detection, so
     * "today" matches how the team reads dates (the app renders all timestamps in
     * IST). The DB stores {@code created_at} in the JVM/DB zone; converting the
     * IST calendar day to a timestamp window is a close enough approximation for
     * this warning/guard (the authoritative block on submit uses the same window).
     */
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /**
     * Duplicate detection for order entry (Req 22.2): whether prior orders exist
     * for a mobile number, and how many (all-time, across all salespeople so a
     * repeat customer is recognised regardless of who entered the earlier order).
     *
     * <p>Also flags a SAME-DAY duplicate: an active (not rejected/cancelled) order
     * already placed TODAY for this mobile — the case a customer reaching two
     * salespeople the same day would create. The response names who placed it and
     * whether that was the current user, so the form can warn before submit. The
     * hard block still lives in {@link #createSalespersonOrder}.
     */
    @Transactional(readOnly = true)
    public DuplicateCheckResponse duplicateCheck(String mobile, AuthPrincipal actor) {
        if (mobile == null || mobile.isBlank()) {
            throw new ValidationException("A mobile number is required for duplicate detection.");
        }
        String trimmed = mobile.trim();
        long count = orderRepository.countByCustomerMobile(trimmed);

        Optional<OrderEntity> todayOrder = latestActiveTodayOrder(trimmed);
        if (todayOrder.isEmpty()) {
            return new DuplicateCheckResponse(trimmed, count > 0, count, false, null, null, false);
        }
        OrderEntity existing = todayOrder.get();
        boolean mine = actor != null && actor.userId() != null
                && actor.userId().equals(existing.getCreatedBy());
        String placedBy = resolveSalespersonName(existing.getCreatedBy());
        return new DuplicateCheckResponse(
                trimmed, count > 0, count, true, existing.getOrderCode(), placedBy, mine);
    }

    /** Backward-compatible overload (no actor) used by non-salesperson callers/tests. */
    @Transactional(readOnly = true)
    public DuplicateCheckResponse duplicateCheck(String mobile) {
        return duplicateCheck(mobile, null);
    }

    /**
     * Active salespeople + team leads an ADMIN may place an order on behalf of
     * (the "place on behalf of" picker on the New Order form). Team leads are
     * listed first, then salespeople, each alphabetical by display name; inactive
     * users are omitted. Returns empty when the staff directory is unavailable.
     */
    @Transactional(readOnly = true)
    public List<com.shifa.oms.order.dto.AssignableCreatorResponse> assignableCreators() {
        if (userRepository == null) {
            return List.of();
        }
        List<com.shifa.oms.auth.User> users = new ArrayList<>();
        users.addAll(userRepository.findByRoleOrderByCreatedAtDescIdDesc(
                com.shifa.oms.auth.Role.TEAM_LEAD));
        users.addAll(userRepository.findByRoleOrderByCreatedAtDescIdDesc(
                com.shifa.oms.auth.Role.SALESPERSON));
        return users.stream()
                .filter(com.shifa.oms.auth.User::isActive)
                .map(com.shifa.oms.order.dto.AssignableCreatorResponse::from)
                .toList();
    }

    /**
     * The most recent ACTIVE (not rejected/cancelled) order placed TODAY (IST) for
     * a mobile, or empty when none. Backs both the pre-submit warning and the
     * authoritative same-day duplicate guard so they agree on what "today" means.
     */
    private Optional<OrderEntity> latestActiveTodayOrder(String mobile) {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        LocalDateTime from = today.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();
        List<OrderEntity> todays =
                orderRepository.findActiveByCustomerMobileInWindow(mobile, from, to);
        return todays.isEmpty() ? Optional.empty() : Optional.of(todays.get(0));
    }

    /**
     * Customer + shipping details from the customer's MOST RECENT order, to
     * pre-fill the New Order form when a known mobile is entered (so a repeat
     * customer's details aren't re-typed). Looks across all salespeople like the
     * duplicate check; returns an empty (found=false) result when there is no
     * prior order. Order-specific data (items, payment, notes) is never returned.
     */
    @Transactional(readOnly = true)
    public CustomerPrefillResponse lastCustomerByMobile(String mobile) {
        if (mobile == null || mobile.isBlank()) {
            throw new ValidationException("A mobile number is required to look up a customer.");
        }
        return orderRepository.findFirstByCustomerMobileOrderByCreatedAtDescIdDesc(mobile.trim())
                .map(CustomerPrefillResponse::from)
                .orElseGet(CustomerPrefillResponse::empty);
    }

    // --- Payment tracking views (Req 21) ------------------------------------

    /**
     * Role-scoped order detail exposing payment tracking fields (Req 21.1, 5.5)
     * and, when a courier record exists, the shipment fields (AWB, courier name,
     * tracking link, estimated delivery) built via {@link TrackingService}
     * reusing the {@code /api/track} tracking-link logic (Req 13.4, 14.1).
     */
    @Transactional(readOnly = true)
    public OrderResponse getOrder(Long id, AuthPrincipal actor) {
        OrderEntity order = loadScoped(id, actor);
        // Item 1: resolve each line product's primary image in a single batch
        // query (avoids an N+1 across the order's lines) so the detail view can
        // render a per-item thumbnail.
        OrderResponse base = OrderResponse.from(order, primaryImageKeys(order));
        OrderResponse response = trackingService.shipmentFor(order.getId())
                .map(s -> base.withShipment(
                        s.awb(), s.courierName(), s.trackingUrl(), s.estimatedDelivery()))
                // No AWB (in-house delivery, or a partner recorded without a
                // tracking number) — still surface who has the parcel, if known.
                .orElseGet(() -> trackingService.courierNameFor(order.getId())
                        .map(base::withCourierName)
                        .orElse(base));
        // Enrich with the QuikShipX mirror (status label, hosted label URL, their
        // order id) when a shipment has been published for this order.
        if (orderShipmentRepository != null) {
            OrderResponse withCourier = response;
            response = orderShipmentRepository.findByOrderId(order.getId())
                    .map(s -> withCourier.withQuikShip(
                            s.getQuikShipXStatus(), s.getLabelUrl(), s.getShipperOrderId(), s.isTest()))
                    .orElse(withCourier);
        }
        // Surface who punched the order (created_by → display name), so the
        // order-detail drawer shows the salesperson. Best-effort: omitted when the
        // staff directory is unavailable or the creator no longer exists.
        String salespersonName = resolveSalespersonName(order.getCreatedBy());
        if (salespersonName != null) {
            response = response.withSalesperson(salespersonName);
        }
        if (orderCreatedAtCorrectionRepository != null) {
            response = response.withCreatedAtCorrected(
                    orderCreatedAtCorrectionRepository.existsByOrderId(order.getId()));
        }
        return response;
    }

    /** The display name (full name, else username) of the given user id, or null. */
    private String resolveSalespersonName(Long userId) {
        if (userRepository == null || userId == null) {
            return null;
        }
        return userRepository.findById(userId)
                .map(u -> (u.getFullName() != null && !u.getFullName().isBlank())
                        ? u.getFullName() : u.getUsername())
                .orElse(null);
    }

    /**
     * Maps each line product's id to its primary (first PUBLISHED, lowest
     * sort-order) image key, batch-loading all line products' images in one
     * query (item 1). Returns an empty map when the order has no product-backed
     * lines. Products without a published image are simply absent from the map.
     */
    private Map<Long, String> primaryImageKeys(OrderEntity order) {
        List<Long> productIds = order.getLineItems().stream()
                .map(OrderLineItem::getProductId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> byProduct = new LinkedHashMap<>();
        // Ordered by (productId, sortOrder): the first row seen per product is
        // its primary image, so keep only the first.
        for (ProductImage image : productImageRepository.findPublishedByProductIds(productIds)) {
            byProduct.putIfAbsent(image.getProductId(), image.getObjectKey());
        }
        return byProduct;
    }

    /** Lists payment transactions without exposing proof storage keys. */
    @Transactional(readOnly = true)
    public List<OrderPaymentResponse> listPayments(Long id, AuthPrincipal actor) {
        return loadScoped(id, actor).getPayments().stream()
                .map(OrderPaymentResponse::from)
                .toList();
    }

    /**
     * Loads the payment screenshot for an order (Req 21.2). The controller gates
     * this to ACCOUNTANT/ADMIN; here we resolve the stored object by the order's
     * screenshot key.
     */
    @Transactional(readOnly = true)
    public StorageService.StoredObject getPaymentScreenshot(Long id) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        String key = order.getPaymentScreenshotKey();
        if (key == null || key.isBlank()) {
            throw new ResourceNotFoundException("Order " + id + " has no payment screenshot.");
        }
        return storageService.load(key)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "The payment screenshot for order " + id + " could not be found."));
    }

    /**
     * Lists every payment proof attached to an order, in upload order (V65).
     *
     * <p>Returns metadata only; the bytes are streamed per proof by
     * {@link #getPaymentScreenshot(Long, Long)}. Orders that predate V65 have their
     * single legacy proof backfilled as the primary one, so this never regresses a
     * historical order to "no proof". An order with no proof yields an empty list
     * rather than a 404 — the absence of proofs is a normal state (pure COD).
     */
    @Transactional(readOnly = true)
    public List<PaymentScreenshotResponse> listPaymentScreenshots(Long id) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        return order.getPaymentScreenshots().stream()
                .map(PaymentScreenshotResponse::from)
                .toList();
    }

    /**
     * Loads one specific payment proof of an order by its id (V65).
     *
     * <p>The proof must belong to the given order; a proof id from another order
     * yields a 404 rather than leaking it, so the order id in the path is an
     * enforced part of the lookup and not merely decorative.
     */
    @Transactional(readOnly = true)
    public StorageService.StoredObject getPaymentScreenshot(Long id, Long screenshotId) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        OrderPaymentScreenshot screenshot = order.getPaymentScreenshots().stream()
                .filter(s -> s.getId() != null && s.getId().equals(screenshotId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payment screenshot " + screenshotId + " does not exist for order " + id + "."));
        return storageService.load(screenshot.getStorageKey())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "The payment screenshot for order " + id + " could not be found."));
    }

    // --- Internal helpers ---------------------------------------------------

    /**
     * Loads an order, enforcing scoping (Req 5.5) with a 404 when out of scope: a
     * salesperson sees only their own order; a team lead sees an order created by
     * any of their assigned salespeople; admin/accountant see any order.
     */
    private OrderEntity loadScoped(Long id, AuthPrincipal actor) {
        Optional<List<Long>> scope = scopeResolver.creatorScope(actor);
        if (scope.isPresent()) {
            List<Long> ids = scope.get();
            if (ids.isEmpty()) {
                throw new ResourceNotFoundException("Order " + id + " does not exist.");
            }
            Optional<OrderEntity> found = ids.size() == 1
                    ? orderRepository.findByIdAndCreatedBy(id, ids.get(0))
                    : orderRepository.findByIdAndCreatedByIn(id, ids);
            return found.orElseThrow(
                    () -> new ResourceNotFoundException("Order " + id + " does not exist."));
        }
        return orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
    }

    /**
     * A line with its applied rate and computed total, snapshotting the per-line
     * name / HSN / GST at order time (Feature 2) so a historical invoice is stable
     * even if the product later changes.
     *
     * <p>{@code product} is the resolved catalogue product for a normal line (used
     * for stock reservation + the salesperson price band). It is {@code null} for
     * an <strong>ad-hoc</strong> store line (e.g. a consultation fee) that has no
     * catalogue entry — such a line carries its own {@code productId==null},
     * {@code productName}, {@code hsnCode} and {@code gstRate}, and is never
     * stock-reserved.
     */
    private record PricedLine(Product product, Long productId, String productName,
                              String hsnCode, BigDecimal gstRate, int quantity, Money rate) {

        /** A normal catalogue line: snapshot id/name/HSN/GST from the product. */
        static PricedLine ofProduct(Product product, String productName, int quantity, Money rate) {
            return new PricedLine(product, product.getId(), productName,
                    product.getHsnCode(), product.getGstRate(), quantity, rate);
        }

        /** An ad-hoc (non-catalogue) line: no product, explicit name/HSN/GST. */
        static PricedLine adHoc(String name, String hsnCode, BigDecimal gstRate, int quantity, Money rate) {
            return new PricedLine(null, null, name, hsnCode, gstRate, quantity, rate);
        }

        OrderLineItem toEntity() {
            Money lineTotal = rate.multiply(quantity);
            return new OrderLineItem(productId, productName, hsnCode, gstRate,
                    quantity, rate.toBigDecimal(), lineTotal.toBigDecimal());
        }
    }

    /**
     * Prices salesperson lines: rate = override when supplied, else product sale
     * (auto-fetch) price (Req 7.2, 7.3), then enforces the per-line price band
     * {@code [minimum_rate, mrp]} (product-catalog-pricing-gst Req 5.2). Legacy
     * products with a null minimum use the sale price as the floor.
     */
    private List<PricedLine> priceLines(List<LineItemRequest> items) {
        List<PricedLine> priced = new ArrayList<>(items.size());
        for (LineItemRequest item : items) {
            Product product = requireProduct(item.productId());
            BigDecimal rate = item.rate() != null ? item.rate() : product.getSalePrice();
            requireRateWithinBand(product, rate);
            priced.add(PricedLine.ofProduct(product, product.getName(), item.quantity(), Money.of(rate)));
        }
        return priced;
    }

    /**
     * Prices in-shop (POS / store) lines (store-order feature). A line may be a
     * catalogue product OR an ad-hoc item (consultation fee, one-off charge):
     * <ul>
     *   <li>catalogue line ({@code productId} set): rate = override when supplied,
     *       else the product sale price. The salesperson price band is NOT enforced
     *       — an admin at the counter may discount/negotiate.</li>
     *   <li>ad-hoc line ({@code productId} null): a {@code name} and a {@code rate}
     *       are required; GST defaults to 0 (exempt) unless supplied; no stock.</li>
     * </ul>
     */
    private List<PricedLine> priceStoreLines(List<StoreLineItemRequest> items) {
        List<PricedLine> priced = new ArrayList<>(items.size());
        for (StoreLineItemRequest item : items) {
            if (item.isAdHoc()) {
                String name = trimToNull(item.name());
                if (name == null) {
                    throw new ValidationException(
                            "A custom item needs a name (e.g. \"Consultation fee\").");
                }
                if (item.rate() == null) {
                    throw new ValidationException("A custom item needs a price.");
                }
                BigDecimal gstRate = item.gstRate() != null ? item.gstRate() : BigDecimal.ZERO;
                priced.add(PricedLine.adHoc(
                        name, trimToNull(item.hsnCode()), gstRate, item.quantity(), Money.of(item.rate())));
            } else {
                Product product = requireProduct(item.productId());
                BigDecimal rate = item.rate() != null ? item.rate() : product.getSalePrice();
                priced.add(PricedLine.ofProduct(product, product.getName(), item.quantity(), Money.of(rate)));
            }
        }
        return priced;
    }

    /**
     * Rejects a per-line selling rate outside the product's price band
     * {@code [minimum_rate, mrp]} with a message naming the allowed range
     * (Req 5.2). Floor falls back to the sale price when no minimum is set.
     */
    private void requireRateWithinBand(Product product, BigDecimal rate) {
        BigDecimal floor = product.getMinimumRate() != null
                ? product.getMinimumRate() : product.getSalePrice();
        BigDecimal ceiling = product.getMrp();
        if (floor != null && rate.compareTo(floor) < 0) {
            throw new ValidationException("The price for '" + product.getName()
                    + "' must be at least " + floor.toPlainString()
                    + " (allowed range " + floor.toPlainString() + "–"
                    + (ceiling != null ? ceiling.toPlainString() : "") + ").");
        }
        if (ceiling != null && rate.compareTo(ceiling) > 0) {
            throw new ValidationException("The price for '" + product.getName()
                    + "' must not exceed the MRP " + ceiling.toPlainString()
                    + " (allowed range " + (floor != null ? floor.toPlainString() : "0") + "–"
                    + ceiling.toPlainString() + ").");
        }
    }

    /** Maps priced lines to the pure pricing engine's inputs (quantity, rate, product GST rate). */
    private static List<OrderPricing.LineInput> toPricingLines(List<PricedLine> priced) {
        List<OrderPricing.LineInput> inputs = new ArrayList<>(priced.size());
        for (PricedLine line : priced) {
            inputs.add(new OrderPricing.LineInput(
                    line.quantity(), line.rate().toBigDecimal(), line.gstRate()));
        }
        return inputs;
    }

    /**
     * Reserves stock for every tracked line product within the current
     * (order-creation) transaction: decrements on-hand and records a SALE
     * movement, rejecting the order with a {@link ValidationException} if a
     * tracked product lacks sufficient stock (Feature 1). Non-tracked products
     * are ignored.
     */
    private void reserveStock(List<PricedLine> priced, Long userId, String orderCode) {
        String reason = "Order " + orderCode;
        for (PricedLine line : priced) {
            // Ad-hoc store lines (consultation fee, one-off charge) have no
            // catalogue product, so there is no stock to reserve for them.
            if (line.product() != null) {
                stockService.recordSale(line.product(), line.quantity(), reason, userId);
            }
        }
    }

    private Product requireProduct(Long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() -> new ValidationException("Product " + productId + " does not exist."));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizeUtr(String value) {
        return UtrNormalizer.normalize(value);
    }

    private void requirePositiveTotal(Money total) {
        if (total.isZero() || total.isNegative()) {
            throw new ValidationException("An order must have a positive Total_Amount.");
        }
    }

    /**
     * The minimum amount that must be collected upfront on a new order (client
     * policy: no COD/₹0 orders — Full or Partial payment only, with at least ₹100
     * paid before the order proceeds).
     */
    private static final Money MIN_UPFRONT_PAYMENT = Money.of(100L);

    /**
     * Enforces the minimum-upfront-payment policy at order entry: the amount
     * received must be at least ₹100, or the full total when the total is under
     * ₹100 (a small order can't require more than it costs). A ₹0 order is no
     * longer permitted. Rejected with a 400 before anything is persisted.
     */
    private void requireMinimumUpfront(Money received, Money total) {
        Money floor = total.compareTo(MIN_UPFRONT_PAYMENT) < 0 ? total : MIN_UPFRONT_PAYMENT;
        if (received.compareTo(floor) < 0) {
            throw new ValidationException(
                    "At least ₹" + floor.toBigDecimal().toPlainString()
                            + " must be collected upfront (full or partial payment) — a ₹0 order is not allowed.");
        }
    }

    /**
     * Rejects a same-day duplicate order (client): if an active (not
     * rejected/cancelled) order already exists TODAY for this customer mobile,
     * creation is blocked with a 400 that names the existing order and who placed
     * it — so a salesperson learns another salesperson already punched the same
     * customer today, rather than silently creating a duplicate. A blank mobile is
     * left to the existing field validation.
     */
    private void requireNoSameDayDuplicate(String mobile, AuthPrincipal actor,
                                           Set<Long> newProductIds) {
        if (mobile == null || mobile.isBlank() || newProductIds == null || newProductIds.isEmpty()) {
            return;
        }
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        LocalDateTime from = today.atStartOfDay();
        LocalDateTime to = today.plusDays(1).atStartOfDay();
        // Scan every active order the customer already has today; block only when
        // one of them contains a product also in this new order (same mobile + same
        // item = a real duplicate). Different-item orders the same day are allowed.
        for (OrderEntity existing : orderRepository.findActiveByCustomerMobileInWindow(
                mobile.trim(), from, to)) {
            String repeated = firstRepeatedProductName(existing, newProductIds);
            if (repeated == null) {
                continue;
            }
            boolean mine = actor != null && actor.userId() != null
                    && actor.userId().equals(existing.getCreatedBy());
            String placedBy = resolveSalespersonName(existing.getCreatedBy());
            String who = mine ? "you" : (placedBy != null ? placedBy : "another salesperson");
            throw new ValidationException(
                    "This customer already has an order today (" + existing.getOrderCode()
                            + ", by " + who + ") that includes \"" + repeated
                            + "\". A repeat order for the same item on the same day isn't allowed — "
                            + "please check the existing order, or change the items before creating another.");
        }
    }

    /**
     * The name of the first line item in {@code existing} whose product id is also
     * in {@code newProductIds}, or null when there is no product overlap.
     */
    private static String firstRepeatedProductName(OrderEntity existing, Set<Long> newProductIds) {
        for (OrderLineItem li : existing.getLineItems()) {
            if (li.getProductId() != null && newProductIds.contains(li.getProductId())) {
                return li.getProductName();
            }
        }
        return null;
    }

    /** The user an order is attributed to (created_by + history actor + stock credit). */
    private record EffectiveCreator(Long userId, String username) {
    }

    /**
     * Resolves who a new order is attributed to. Normally this is the acting user
     * (a salesperson/team lead/admin punching their own order). When an ADMIN uses
     * "place on behalf of" with {@code onBehalfOfUserId}, the order is attributed
     * to that chosen user instead — validated to be an ACTIVE {@code SALESPERSON}
     * or {@code TEAM_LEAD}. Only an admin may set the field; a non-admin sending it,
     * an unknown/inactive user, or an ineligible role is rejected with a 400.
     */
    private EffectiveCreator resolveEffectiveCreator(Long onBehalfOfUserId, AuthPrincipal actor) {
        if (onBehalfOfUserId == null) {
            return new EffectiveCreator(actor.userId(), actor.username());
        }
        // Only an admin may attribute an order to someone else.
        if (actor.role() != com.shifa.oms.auth.Role.ADMIN) {
            throw new ValidationException(
                    "Only an admin can place an order on behalf of another user.");
        }
        // Attributing to yourself is fine (no-op); skip the directory lookup.
        if (onBehalfOfUserId.equals(actor.userId())) {
            return new EffectiveCreator(actor.userId(), actor.username());
        }
        if (userRepository == null) {
            throw new ValidationException(
                    "Placing an order on behalf of another user is not available in this context.");
        }
        com.shifa.oms.auth.User target = userRepository.findById(onBehalfOfUserId)
                .orElseThrow(() -> new ValidationException(
                        "The selected user does not exist."));
        com.shifa.oms.auth.Role role = target.getRole();
        if (role != com.shifa.oms.auth.Role.SALESPERSON
                && role != com.shifa.oms.auth.Role.TEAM_LEAD) {
            throw new ValidationException(
                    "An order can only be placed on behalf of a salesperson or team lead.");
        }
        if (!target.isActive()) {
            throw new ValidationException(
                    "The selected user is inactive and cannot be assigned new orders.");
        }
        return new EffectiveCreator(target.getId(), target.getUsername());
    }

    /** The resolved shipping address to persist (domestic or international). */
    private record ResolvedAddress(String addressLine, String city, String state,
                                   String postalCode, String country) {
    }

    /**
     * Resolves and validates the shipping address for the order's destination
     * (India/Outside India, V67). {@code addressLine} is always required. For a
     * DOMESTIC order (blank country, or "India") the structured city + state +
     * 6-digit postal code are required (mirroring the historical rule, enforced
     * here so the DTO can accept a blank address for international orders). For an
     * INTERNATIONAL order the country is recorded and city/state/postalCode are
     * stored empty (the full address lives in {@code addressLine}).
     */
    private ResolvedAddress resolveAddress(CreateOrderRequest request) {
        return resolveAddress(request.addressLine(), request.city(), request.state(),
                request.postalCode(), request.country());
    }

    /**
     * Field-level overload of {@link #resolveAddress(CreateOrderRequest)} so the
     * edit path ({@link UpdateOrderRequest}) applies the identical India/Outside
     * India rule. See that method for the semantics.
     */
    private ResolvedAddress resolveAddress(String rawAddressLine, String rawCity, String rawState,
                                           String rawPostalCode, String rawCountry) {
        String addressLine = trimToNull(rawAddressLine);
        if (addressLine == null) {
            throw new ValidationException("A delivery address is required.");
        }
        String country = trimToNull(rawCountry);
        boolean international = country != null && !country.equalsIgnoreCase("India");
        if (international) {
            // Structured parts are meaningless for an international address; store
            // them empty (columns are NOT NULL) and keep the free-text in addressLine.
            return new ResolvedAddress(addressLine, "", "", "", country);
        }
        // Domestic (India): the structured address is required.
        String city = trimToNull(rawCity);
        String state = trimToNull(rawState);
        String postalCode = trimToNull(rawPostalCode);
        if (city == null || state == null || postalCode == null) {
            throw new ValidationException(
                    "City, state and a 6-digit pincode are required for an order within India.");
        }
        if (!postalCode.matches("\\d{6}")) {
            throw new ValidationException("postalCode must be exactly 6 digits.");
        }
        // country stays null for a domestic order.
        return new ResolvedAddress(addressLine, city, state, postalCode, null);
    }

    /** Fills a payment transaction from an order-entry capture. */
    /** Cash is available to ADMIN portal punches and POS, but never to salesperson/team-lead portal punches. */
    private static void requirePortalPaymentMethodAllowed(String method, AuthPrincipal actor) {
        if (isCashMethod(method) && actor != null && actor.role() != Role.ADMIN) {
            throw new ValidationException(
                    "Cash payments are available only for POS orders or admin order entry. Select a bank or QR method.");
        }
    }

    /**
     * Enforces the V115 salesperson-order rule that every upfront payment names
     * the receiving account. The nullable repository guard preserves the legacy
     * unit-test constructors; Spring production wiring always supplies it.
     */
    private void requireSalespersonReceivingAccount(PaymentCapture capture, Money amountReceived) {
        if (bankAccountRepository != null
                && amountReceived != null
                && amountReceived.compareTo(Money.ZERO) > 0
                && capture != null
                && capture.requiresAccount()
                && capture.accountId() == null) {
            throw new ValidationException(
                    "Select the receiving bank or QR account before punching this order.");
        }
    }

    private PaymentCapture resolvePaymentCapture(String methodRaw, Long accountId, String utrRaw,
                                                 BigDecimal amount, Long currentOrderId) {
        // The method comes from the admin-managed master: a blank code means the default method,
        // and an unknown or deactivated one is rejected. Without the master (legacy unit
        // constructors) the historical built-in codes apply.
        PaymentMethod configured = paymentMethodService == null ? null : paymentMethodService.requireUsable(methodRaw);
        String method = configured != null ? configured.getCode() : legacyMethodCode(methodRaw);
        boolean requiresAccount = !isCashMethod(method) && (configured != null
                ? configured.isRequiresAccount() : legacyRequiresAccount(method));
        BankAccountType linkedType = configured == null ? null : configured.getLinkedAccountType();
        String utr = normalizeUtr(utrRaw);
        if (bankAccountRepository == null) {
            return new PaymentCapture(method, requiresAccount, accountId, null, null, utr);
        }
        if (amount == null || amount.signum() <= 0) {
            return new PaymentCapture(method, requiresAccount, null, null, null, null);
        }
        // Cash is recorded as CASH but never carries a bank/QR account or UTR.
        // This is the deliberate exception to the portal receiving-account rule.
        if (!requiresAccount && linkedType == null) {
            return new PaymentCapture(method, false, null, null, null, null);
        }
        // A linked method (e.g. Credit Card Link -> the Shopify settlement account) fills the
        // account in for the salesperson when the client did not send one.
        Long linkedAccountId = linkedType == null ? null : paymentMethodService.linkedAccountId(configured);
        if (linkedType != null && accountId == null) {
            if (linkedAccountId == null) {
                throw new ValidationException("No active " + describe(linkedType) + " account is set up for \""
                        + configured.getLabel() + "\". Ask an admin to add one in Settings.");
            }
            accountId = linkedAccountId;
        }
        if (requiresAccount && accountId == null) {
            throw new ValidationException("Select the bank/QR account that received the payment.");
        }
        // The UTR/reference is OPTIONAL: a salesperson may not have it at punch time. When one is
        // given it is still checked for reuse on the same account below; when it is blank it is
        // stored as NULL, which the duplicate check and the unique index both ignore.
        if (accountId == null) {
            return new PaymentCapture(method, requiresAccount, null, null, null, utr);
        }
        com.shifa.oms.settings.BankAccount account = bankAccountRepository.findById(accountId)
                .orElseThrow(() -> new ValidationException("The selected receiving bank account does not exist."));
        if (!account.isActive()) {
            throw new ValidationException("The selected receiving bank account is inactive.");
        }
        if (linkedType != null && account.getAccountType() != linkedType
                && !account.getId().equals(linkedAccountId)) {
            throw new ValidationException("\"" + configured.getLabel() + "\" must be received in a "
                    + describe(linkedType) + " account.");
        }
        if (utr != null && orderPaymentRepository != null
                && orderPaymentRepository.countDuplicateUtr(account.getId(), utr, currentOrderId) > 0) {
            throw new ValidationException("This UTR/reference is already recorded for the selected receiving account.");
        }
        return new PaymentCapture(method, requiresAccount, account.getId(), account.getDisplayName(),
                account.maskedAccountNumber(), utr);
    }

    /** Method code used when no payment-method master is wired (legacy unit constructors). */
    private static String legacyMethodCode(String raw) {
        return raw == null || raw.isBlank() ? "UPI_QR" : raw.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private static boolean isCashMethod(String code) {
        return code != null && "CASH".equalsIgnoreCase(code.trim());
    }

    private static boolean legacyRequiresAccount(String code) {
        return "UPI_QR".equals(code) || "BANK_TRANSFER".equals(code);
    }

    /** "SHOPIFY_SETTLEMENT" -> "shopify settlement", for error messages. */
    private static String describe(BankAccountType type) {
        return type.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' ');
    }

    private record PaymentCapture(String method, boolean requiresAccount, Long accountId, String accountName,
                                  String accountMasked, String utr) {
        static PaymentCapture none() { return new PaymentCapture(null, false, null, null, null, null); }
    }

    /**
     * The ordered, de-duplicated set of payment proofs for a new order (V65): the
     * legacy single {@code paymentScreenshotKey} first (so it stays the primary
     * proof), then any additional {@code paymentScreenshotKeys}. Null/blank entries
     * are dropped. An order with no proofs yields an empty list.
     */
    private static List<String> effectiveScreenshotKeys(CreateOrderRequest request) {
        return OrderPaymentProofs.keysOf(request.paymentScreenshotKey(), request.paymentScreenshotKeys());
    }

    /**
     * Resolves the ordered, de-duplicated payment-proof keys for a store (POS)
     * order — the legacy single key first (primary), then any extras — mirroring
     * {@link #effectiveScreenshotKeys(CreateOrderRequest)} for the salesperson path.
     */
    private static List<String> storeScreenshotKeys(StoreOrderRequest request) {
        return OrderPaymentProofs.keysOf(request.paymentScreenshotKey(), request.paymentScreenshotKeys());
    }

    /** Fills line items, amounts, initial status, payment proofs, and the creation history row. */
    private void populateAggregate(OrderEntity order, List<PricedLine> priced,
                                   PaymentCalculation calc, List<String> screenshotKeys,
                                   String actor, String source) {
        populateAggregate(order, priced, calc, screenshotKeys, PaymentCapture.none(), actor, source);
    }

    /** Fills the aggregate and records the payment account/UTR snapshot when available. */
    private void populateAggregate(OrderEntity order, List<PricedLine> priced,
                                   PaymentCalculation calc, List<String> screenshotKeys,
                                   PaymentCapture paymentCapture, String actor, String source) {
        for (PricedLine line : priced) {
            order.addLineItem(line.toEntity());
        }
        order.applyAmounts(
                calc.totalAmount().toBigDecimal(),
                calc.amountReceived().toBigDecimal(),
                calc.remainingAmount().toBigDecimal(),
                calc.codAmount().toBigDecimal(),
                calc.paymentStatus());
        // Amount the customer still owes at creation equals the COD amount.
        order.setCustomerOutstanding(calc.codAmount().toBigDecimal());
        order.setOrderStatus(OrderStatus.INITIAL);
        // Attach every payment proof in upload order (V65). The first one is mirrored
        // onto the legacy orders.payment_screenshot_key column by the aggregate, so
        // the screenshot-required rule and the paymentScreenshotAvailable projections
        // keep working unchanged. Filename / MIME type / size are not known here (the
        // upload was staged earlier and yields only an opaque key), so they stay null
        // and the read path takes them from the storage layer.
        for (String key : screenshotKeys) {
            // Compute a SHA-256 of the stored proof so the payment verification queue
            // can flag the same image reused across orders (dup-detection, V72).
            // Best-effort: a storage read failure just leaves the hash null (no flag).
            order.addPaymentScreenshot(key, null, null, null, screenshotHash(key));
        }

        if (!calc.amountReceived().isZero()) {
            order.addPayment(new OrderPayment(
                    calc.amountReceived().toBigDecimal(), OrderPaymentProofs.primary(screenshotKeys),
                    paymentCapture.method(), paymentCapture.accountId(), paymentCapture.accountName(),
                    paymentCapture.accountMasked(), paymentCapture.utr()));
        }

        // Creation history row: null from-status → initial status (Req 8.2, 8.4).
        order.addStatusHistory(new OrderStatusHistory(null, OrderStatus.INITIAL, actor, source));
    }
}
