package com.shifa.oms.packing;

import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.User;
import com.shifa.oms.auth.UserRepository;
import com.shifa.oms.common.ResourceNotFoundException;
import com.shifa.oms.order.Actor;
import com.shifa.oms.order.OrderEntity;
import com.shifa.oms.order.OrderRepository;
import com.shifa.oms.order.OrderWorkflowService;
import com.shifa.oms.order.RtoReason;
import com.shifa.oms.order.dto.OrderResponse;
import com.shifa.oms.packing.dto.HandoverRequest;
import com.shifa.oms.packing.dto.MarkRtoRequest;
import com.shifa.oms.packing.dto.PackingChecklistResponse;
import com.shifa.oms.packing.dto.PackingQueueResponse;
import com.shifa.oms.packing.dto.PackingQueueRow;
import com.shifa.oms.packing.dto.PackingScanPreviewResponse;
import com.shifa.oms.packing.dto.PackingScanResponse;
import com.shifa.oms.packing.dto.PickListResponse;
import com.shifa.oms.packing.dto.RtoScanPreviewResponse;
import com.shifa.oms.performance.PerformancePeriod;
import com.shifa.oms.product.Product;
import com.shifa.oms.product.ProductRepository;
import com.shifa.oms.platform.outbox.OutboxEventPublisher;
import com.shifa.oms.quikshipx.QuikShipXProperties;
import com.shifa.oms.statemachine.OrderStatus;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Packing application service (design: "Order / OMS Module" — packing scan;
 * Req 11).
 *
 * <p>A returned parcel can be scanned using our order code, a QuikShipX
 * shipper order id/AWB, a generic courier AWB, or a partner QR payload that
 * contains one of those values. Scanning resolves an order into a review
 * modal; only an explicit confirmation marks it RTO. The backend records
 * {@code OTHER} because the barcode cannot reliably identify the specific
 * delivery-failure category. Ineligible scans are returned as a read-only
 * status message.
 *
 * <ul>
 *   <li><strong>Packed</strong> (Req 11.1): the order is in
 *       {@code Label_Generated}, so it transitions to {@code Packed} through the
 *       shared {@link OrderStatusStateMachine} (actor = the packing user, source
 *       {@code PACKING}), writing one {@code status_history} row (Req 8.4). An
 *       {@code ORDER_PACKED} outbox event is persisted in the same transaction so
 *       the admin real-time notification (Req 11.2) is delivered by task 19 and
 *       never lost even if no admin is currently connected.</li>
 *   <li><strong>Not recognized</strong> (Req 11.3): no order matches the barcode
 *       — {@link BarcodeNotRecognizedException} (404).</li>
 *   <li><strong>Wrong status</strong> (Req 11.4): the order exists but is not in
 *       {@code Label_Generated} — {@link OrderNotPackableException} (409) carrying
 *       the current status, and the order is left unchanged.</li>
 * </ul>
 *
 * <p>The wrong-status case is enforced here (rather than relying solely on the
 * state machine) so the rejection can report the current status precisely; the
 * state machine would also reject the transition, but this gives the packer a
 * clearer, status-aware error.
 */
@Service
public class PackingService {

    private static final Logger log = LoggerFactory.getLogger(PackingService.class);

    private static final String SOURCE_PACKING = "PACKING";

    /**
     * Statuses from which a manual RTO mark is a legal move (mirrors the RTO edges in
     * the state machine). Includes the failed/refused outcomes: once a delivery
     * attempt has failed, marking the parcel returned-to-origin is how the order is
     * closed out — and it raises the credit note that reverses the sale for GST.
     */
    private static final java.util.Set<OrderStatus> RTO_ELIGIBLE_STATUSES = java.util.EnumSet.of(
            OrderStatus.HANDED_TO_DELIVERY, OrderStatus.COURIER_ASSIGNED,
            OrderStatus.DISPATCHED, OrderStatus.IN_TRANSIT, OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.CUSTOMER_REJECTED, OrderStatus.DELIVERY_FAILED);

    private final OrderRepository orderRepository;
    private final OutboxEventPublisher outboxEventPublisher;
    private final OrderWorkflowService orderWorkflowService;
    private final UserRepository userRepository;
    /**
     * Optional QuikShipX shipment repository so a scanned barcode can be resolved
     * by the QuikShipX order id / AWB printed on the label (nullable in tests /
     * when the integration isn't wired). See {@link #resolveBarcode(String)}.
     */
    private final com.shifa.oms.quikshipx.OrderShipmentRepository orderShipmentRepository;

    /**
     * Optional product repository so the pick-list can look up SKUs for the
     * products it aggregates (nullable in tests / lightweight call sites; the
     * pick-list simply omits the SKU when unavailable). See {@link #pickList()}.
     */
    private final ProductRepository productRepository;

    /**
     * Optional generic/in-house courier record repository so a scanned barcode
     * can also be resolved by a delivery partner's AWB (label redesign feature —
     * single-barcode label: a courier barcode is what actually gets printed and
     * scanned when a partner is assigned, so the RTO/packing scan flow must
     * recognise it, not just our own order code / QuikShipX). Nullable in tests
     * / lightweight call sites. See {@link #resolveBarcodeMatch(String)}.
     */
    private final com.shifa.oms.courier.CourierRecordRepository courierRecordRepository;

    /** Resolves a matched {@code CourierRecord}'s company id to a display name. Nullable in tests. */
    private final com.shifa.oms.courier.CourierCompanyRepository courierCompanyRepository;

    /**
     * Optional returns service so marking an order RTO also raises a sales-return
     * record for GST/CA reporting (GSTR-1 credit notes): nullable in tests /
     * lightweight call sites, in which case {@link #markRto} simply skips
     * creating a return (behaviour-preserving for existing callers/tests).
     */
    private final com.shifa.oms.returns.ReturnService returnService;
    /** QuikShipX master switch; nullable in legacy unit constructors. */
    private QuikShipXProperties quikShipXProperties;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void setQuikShipXProperties(QuikShipXProperties properties) {
        this.quikShipXProperties = properties;
    }

    /** Test-friendly constructor without the QuikShipX shipment lookup (order-code scan only). */
    public PackingService(OrderRepository orderRepository, OutboxEventPublisher outboxEventPublisher,
                          OrderWorkflowService orderWorkflowService, UserRepository userRepository) {
        this(orderRepository, outboxEventPublisher, orderWorkflowService, userRepository, null, null);
    }

    /**
     * Constructor used by existing test call sites (5 args): wires the QuikShipX
     * shipment lookup only, leaving the pick-list's product/SKU lookup and the
     * generic courier-AWB lookup unwired (pick-list simply omits SKUs; a generic
     * courier AWB scan falls back to "not recognized").
     */
    public PackingService(OrderRepository orderRepository, OutboxEventPublisher outboxEventPublisher,
                          OrderWorkflowService orderWorkflowService, UserRepository userRepository,
                          com.shifa.oms.quikshipx.OrderShipmentRepository orderShipmentRepository) {
        this(orderRepository, outboxEventPublisher, orderWorkflowService, userRepository,
                orderShipmentRepository, null);
    }

    /** Constructor used by existing test call sites (6 args): leaves the generic courier-AWB lookup unwired. */
    public PackingService(OrderRepository orderRepository, OutboxEventPublisher outboxEventPublisher,
                          OrderWorkflowService orderWorkflowService, UserRepository userRepository,
                          com.shifa.oms.quikshipx.OrderShipmentRepository orderShipmentRepository,
                          ProductRepository productRepository) {
        this(orderRepository, outboxEventPublisher, orderWorkflowService, userRepository,
                orderShipmentRepository, productRepository, null, null);
    }

    /**
     * Constructor used by existing test call sites (8 args): leaves the
     * auto-return-on-RTO orchestration unwired (marking RTO then simply skips
     * creating a return record).
     */
    public PackingService(OrderRepository orderRepository, OutboxEventPublisher outboxEventPublisher,
                          OrderWorkflowService orderWorkflowService, UserRepository userRepository,
                          com.shifa.oms.quikshipx.OrderShipmentRepository orderShipmentRepository,
                          ProductRepository productRepository,
                          com.shifa.oms.courier.CourierRecordRepository courierRecordRepository,
                          com.shifa.oms.courier.CourierCompanyRepository courierCompanyRepository) {
        this(orderRepository, outboxEventPublisher, orderWorkflowService, userRepository,
                orderShipmentRepository, productRepository, courierRecordRepository,
                courierCompanyRepository, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public PackingService(OrderRepository orderRepository, OutboxEventPublisher outboxEventPublisher,
                          OrderWorkflowService orderWorkflowService, UserRepository userRepository,
                          com.shifa.oms.quikshipx.OrderShipmentRepository orderShipmentRepository,
                          ProductRepository productRepository,
                          com.shifa.oms.courier.CourierRecordRepository courierRecordRepository,
                          com.shifa.oms.courier.CourierCompanyRepository courierCompanyRepository,
                          com.shifa.oms.returns.ReturnService returnService) {
        this.orderRepository = orderRepository;
        this.outboxEventPublisher = outboxEventPublisher;
        this.orderWorkflowService = orderWorkflowService;
        this.userRepository = userRepository;
        this.orderShipmentRepository = orderShipmentRepository;
        this.productRepository = productRepository;
        this.courierRecordRepository = courierRecordRepository;
        this.courierCompanyRepository = courierCompanyRepository;
        this.returnService = returnService;
    }

    /**
     * The packing team's work queues (oldest-first): orders awaiting packing
     * ({@code Label_Generated}), awaiting handover ({@code Packed}), and awaiting
     * dispatch ({@code Handed_To_Delivery}). Read-only; drives the Packing page
     * so the packer can see what to work on and reprint labels.
     */
    @Transactional(readOnly = true)
    public PackingQueueResponse queue() {
        // Orders to Pack = Label_Generated (both QuikShipX + in-house). Awaiting
        // handover = Packed. After handover an order leaves the packing queues and
        // shows in one of the two read-only status sections, split by partner:
        //   QuikShip status  = COURIER orders in the shipping stages (auto),
        //   In-house deliveries = IN_HOUSE orders in the shipping stages (manual).
        List<OrderEntity> toPack = orderRepository.findByOrderStatusOrderByCreatedAtDesc(OrderStatus.LABEL_GENERATED);
        List<OrderEntity> handover = orderRepository.findByOrderStatusOrderByCreatedAtDesc(OrderStatus.PACKED);
        List<OrderEntity> inFlight = orderRepository.findByOrderStatusInOrderByCreatedAtDesc(SHIPPING_STATUSES);

        // Split the handed-over/in-flight orders by delivery partner.
        List<OrderEntity> quikShip = new java.util.ArrayList<>();
        List<OrderEntity> inHouse = new java.util.ArrayList<>();
        for (OrderEntity o : inFlight) {
            // Only true courier orders (QuikShipX) go to the QuikShip bucket; any
            // non-courier order (IN_HOUSE and the never-reached STORE_PICKUP) goes
            // to the manual in-house section.
            (o.usesCourier() ? quikShip : inHouse).add(o);
        }

        // Batch-resolve salesperson (created_by) names once across every list.
        Map<Long, String> names = resolveSalespersonNames(toPack, handover, inFlight);
        // Batch-load QuikShipX shipments across the to-pack list AND the handed-over /
        // in-flight lists so every row can carry its shipment details — crucially the
        // AWB/tracking id, which the QuickShip Status + In-House status sections surface
        // (so the AWB is visible and clickable for its tracking history), plus the
        // courier label details (print button + printed flag) on the to-pack list.
        List<OrderEntity> withShipments = new java.util.ArrayList<>(toPack.size() + inFlight.size());
        withShipments.addAll(toPack);
        withShipments.addAll(inFlight);
        Map<Long, com.shifa.oms.quikshipx.OrderShipment> shipments = shipmentsByOrderId(withShipments);

        return new PackingQueueResponse(
                rowsWithLabels(toPack, names, shipments),
                rows(handover, names),
                rowsWithLabels(quikShip, names, shipments),
                rowsWithLabels(inHouse, names, shipments));
    }

    /** The shipping-lifecycle statuses shown (read-only) in the two status sections. */
    private static final Set<OrderStatus> SHIPPING_STATUSES = EnumSet.of(
            OrderStatus.HANDED_TO_DELIVERY, OrderStatus.COURIER_ASSIGNED, OrderStatus.DISPATCHED,
            OrderStatus.IN_TRANSIT, OrderStatus.OUT_FOR_DELIVERY);

    /**
     * Legacy "Print Labels" projection, kept for backward compatibility. Since the
     * packing-workflow redesign the QuikShipX label details are surfaced directly on
     * the "Orders to Pack" rows ({@link #queue()} → {@code ordersToPack}), so the
     * dedicated section is no longer the primary UI. This now lists COURIER
     * (non-in-house) orders still awaiting packing ({@code Label_Generated}) that
     * have a QuikShipX shipment, split into those whose courier label still needs
     * printing and those already printed. Read-only.
     */
    @Transactional(readOnly = true)
    public com.shifa.oms.packing.dto.PrintLabelQueueResponse printLabelQueue() {
        List<OrderEntity> labelGenerated =
                orderRepository.findByOrderStatusOrderByCreatedAtDesc(OrderStatus.LABEL_GENERATED);
        List<OrderEntity> orders = labelGenerated.stream()
                .filter(OrderEntity::usesCourier)
                .toList();
        Map<Long, com.shifa.oms.quikshipx.OrderShipment> shipments = shipmentsByOrderId(orders);

        List<com.shifa.oms.packing.dto.PrintLabelRow> toPrint = new java.util.ArrayList<>();
        List<com.shifa.oms.packing.dto.PrintLabelRow> printed = new java.util.ArrayList<>();
        for (OrderEntity order : orders) {
            com.shifa.oms.quikshipx.OrderShipment s = shipments.get(order.getId());
            com.shifa.oms.packing.dto.PrintLabelRow row = printLabelRow(order, s);
            (row.labelPrinted() ? printed : toPrint).add(row);
        }
        return new com.shifa.oms.packing.dto.PrintLabelQueueResponse(toPrint, printed);
    }

    /**
     * Marks the given orders' QuikShipX labels as printed (Packaging "Print Labels"
     * section). Idempotent and tolerant: only Shopify {@code Courier_Assigned}
     * orders with a QuikShipX shipment are marked; anything else (wrong status /
     * no shipment / already printed) is skipped. Does NOT change the order's
     * lifecycle status — the marker only moves the row into the "printed" list.
     * Returns how many were newly marked.
     */
    @Transactional
    public int markLabelsPrinted(List<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty() || orderShipmentRepository == null) {
            return 0;
        }
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        int marked = 0;
        for (com.shifa.oms.quikshipx.OrderShipment s
                : orderShipmentRepository.findByOrderIdIn(new HashSet<>(orderIds))) {
            if (!s.isLabelPrinted()) {
                s.markLabelPrinted(now);
                orderShipmentRepository.save(s);
                marked++;
            }
            // Packing-workflow redesign (Q4): printing the QuikShipX label is the
            // signal that the parcel has been prepared, so the order AUTO-ADVANCES
            // Label_Generated → Packed ("Awaiting Handover"). Idempotent + legality-
            // gated: an order already past Label_Generated (re-print) is left alone.
            OrderEntity order = orderRepository.findById(s.getOrderId()).orElse(null);
            if (order != null && order.getOrderStatus() == OrderStatus.LABEL_GENERATED) {
                orderWorkflowService.applyTransition(
                        order, OrderStatus.PACKED, Actor.system("PACKING", "SYSTEM"));
                orderRepository.save(order);
                outboxEventPublisher.publishOrderPacked(
                        order.getId(), order.getOrderCode(), order.getCustomerName(), "SYSTEM");
                log.debug("Order {} auto-advanced to PACKED on QuikShip label print", order.getOrderCode());
            }
        }
        return marked;
    }

    /**
     * Statuses in which an order sits in one of the packing team's own lists: awaiting pack / handover
     * (the checklist statuses) and the handed-over lists. An order outside these is not the packer's
     * business, so {@link #orderDetail} answers "not found" for it exactly like a missing order.
     */
    private static final Set<OrderStatus> PACKER_VISIBLE_STATUSES = EnumSet.of(
            OrderStatus.APPROVED, OrderStatus.LABEL_GENERATED, OrderStatus.PACKED,
            OrderStatus.HANDED_TO_DELIVERY, OrderStatus.COURIER_ASSIGNED, OrderStatus.DISPATCHED,
            OrderStatus.IN_TRANSIT, OrderStatus.OUT_FOR_DELIVERY,
            OrderStatus.CUSTOMER_REJECTED, OrderStatus.DELIVERY_FAILED);

    /**
     * Read-only details of one order for a packer opening it from their queue. Only orders that are in a
     * packing list are visible; anything else (a pending approval, a delivered or closed order, someone
     * else's customer data) is "not found". It exposes no prices or payment data and offers no way to
     * change anything.
     */
    @Transactional(readOnly = true)
    public com.shifa.oms.packing.dto.PackingOrderDetailResponse orderDetail(Long orderId) {
        OrderEntity order = orderRepository.findById(orderId)
                .filter(o -> PACKER_VISIBLE_STATUSES.contains(o.getOrderStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));
        String salesperson = null;
        if (order.getCreatedBy() != null && userRepository != null) {
            salesperson = userRepository.findById(order.getCreatedBy())
                    .map(u -> u.getFullName() != null && !u.getFullName().isBlank() ? u.getFullName() : u.getUsername())
                    .orElse(null);
        }
        String awb = null;
        String courierName = null;
        if (orderShipmentRepository != null) {
            var shipment = orderShipmentRepository.findByOrderId(orderId).orElse(null);
            if (shipment != null) {
                awb = shipment.getAwb();
                courierName = shipment.getSubCourierName();
            }
        }
        if ((awb == null || awb.isBlank()) && courierRecordRepository != null) {
            var record = courierRecordRepository.findByOrderId(orderId).orElse(null);
            if (record != null) {
                awb = record.getAwb();
                if (courierName == null && record.getCourierCompanyId() != null
                        && courierCompanyRepository != null) {
                    courierName = courierCompanyRepository.findById(record.getCourierCompanyId())
                            .map(com.shifa.oms.courier.CourierCompany::getName).orElse(null);
                }
            }
        }
        List<com.shifa.oms.packing.dto.PackingOrderDetailResponse.Item> items = order.getLineItems().stream()
                .map(line -> new com.shifa.oms.packing.dto.PackingOrderDetailResponse.Item(
                        line.getProductName(), line.getQuantity()))
                .toList();
        int units = items.stream().mapToInt(com.shifa.oms.packing.dto.PackingOrderDetailResponse.Item::quantity).sum();
        String note = order.getNotes() == null || order.getNotes().isBlank() ? null : order.getNotes().trim();
        return new com.shifa.oms.packing.dto.PackingOrderDetailResponse(
                order.getId(), order.getOrderCode(), order.getOrderStatus().name(), order.getCreatedAt(),
                salesperson, order.getCustomerName(), order.getCustomerMobile(), order.getAlternateMobile(),
                order.getAddressLine(), order.getCity(), order.getState(), order.getPostalCode(),
                order.getCountry(), items, units, note, order.getDeliveryMethod().name(), order.usesCourier(),
                awb, courierName, order.getPackageCount(), order.getHandoverName(), order.getHandoverPhone(),
                order.getVehicleNumber(), order.getCodAmount());
    }

    /** Batch-loads the QuikShipX shipment for each order (no N+1); empty when the mirror is unwired. */
    private Map<Long, com.shifa.oms.quikshipx.OrderShipment> shipmentsByOrderId(List<OrderEntity> orders) {
        Map<Long, com.shifa.oms.quikshipx.OrderShipment> byOrderId = new HashMap<>();
        if (orderShipmentRepository == null || orders.isEmpty()) {
            return byOrderId;
        }
        Set<Long> ids = new HashSet<>();
        for (OrderEntity o : orders) {
            ids.add(o.getId());
        }
        for (com.shifa.oms.quikshipx.OrderShipment s : orderShipmentRepository.findByOrderIdIn(ids)) {
            byOrderId.put(s.getOrderId(), s);
        }
        return byOrderId;
    }

    private static com.shifa.oms.packing.dto.PrintLabelRow printLabelRow(
            OrderEntity order, com.shifa.oms.quikshipx.OrderShipment s) {
        return new com.shifa.oms.packing.dto.PrintLabelRow(
                order.getId(),
                order.getOrderCode(),
                order.getCustomerName(),
                order.getTotalAmount(),
                order.getCreatedAt(),
                s == null ? null : s.getAwb(),
                s == null ? null : s.getShipperOrderId(),
                s == null ? null : s.getLabelUrl(),
                s != null && s.isLabelPrinted(),
                s == null ? null : s.getLabelPrintedAt());
    }

    private Map<Long, String> resolveSalespersonNames(List<OrderEntity> pack,
                                                      List<OrderEntity> handover,
                                                      List<OrderEntity> dispatch) {
        Set<Long> ids = new HashSet<>();
        collectCreators(pack, ids);
        collectCreators(handover, ids);
        collectCreators(dispatch, ids);
        Map<Long, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (User u : userRepository.findAllById(ids)) {
            String name = (u.getFullName() != null && !u.getFullName().isBlank())
                    ? u.getFullName() : u.getUsername();
            names.put(u.getId(), name);
        }
        return names;
    }

    private static void collectCreators(List<OrderEntity> orders, Set<Long> ids) {
        for (OrderEntity o : orders) {
            if (o.getCreatedBy() != null) {
                ids.add(o.getCreatedBy());
            }
        }
    }

    private static List<PackingQueueRow> rows(List<OrderEntity> orders, Map<Long, String> names) {
        return orders.stream()
                .map(o -> PackingQueueRow.from(
                        o, o.getCreatedBy() == null ? null : names.get(o.getCreatedBy())))
                .toList();
    }

    /** Like {@link #rows} but attaches each order's QuikShipX shipment label details. */
    private static List<PackingQueueRow> rowsWithLabels(
            List<OrderEntity> orders, Map<Long, String> names,
            Map<Long, com.shifa.oms.quikshipx.OrderShipment> shipments) {
        return orders.stream()
                .map(o -> PackingQueueRow.from(
                        o,
                        o.getCreatedBy() == null ? null : names.get(o.getCreatedBy()),
                        shipments.get(o.getId())))
                .toList();
    }

    /**
     * Resolves a scanned internal-label barcode without changing the order. The
     * caller uses the returned next action to present confirmation before making
     * the corresponding authorised workflow request.
     *
     * @throws BarcodeNotRecognizedException when no order matches the barcode
     */
    @Transactional(readOnly = true)
    public PackingScanPreviewResponse preview(String barcode) {
        return PackingScanPreviewResponse.from(resolveBarcodeMatch(barcode).order());
    }

    /**
     * Scans a barcode and, when valid, moves the matching labelled order to
     * {@code Packed}. The final mutation deliberately rechecks the current state
     * because a preview is not a reservation.
     *
     * @param barcode the scanned barcode value (the order's {@code order_code})
     * @param actor   the packing user (or admin) performing the scan (recorded as actor,
     *                and authorized for the transition by role)
     * @return the success response with the packed order summary (Req 11.1)
     * @throws BarcodeNotRecognizedException when no order matches (Req 11.3)
     * @throws OrderNotPackableException when the order is not {@code Label_Generated} (Req 11.4)
     */
    @Transactional
    public PackingScanResponse scan(String barcode, AuthPrincipal actor) {
        OrderEntity order = resolveBarcodeMatch(barcode).order();

        if (order.getOrderStatus() != OrderStatus.LABEL_GENERATED) {
            // Recheck after preview and surface the current status without mutation.
            throw new OrderNotPackableException(order.getOrderCode(), order.getOrderStatus());
        }

        // Centralized transition: authorize (role) → apply (409 on illegal) →
        // status + one history row → audit, all in OrderWorkflowService.
        orderWorkflowService.applyTransition(
                order, OrderStatus.PACKED, Actor.user(actor, SOURCE_PACKING));
        OrderEntity saved = orderRepository.save(order);

        // Persist the packed event for the admin real-time notification (Req 11.2,
        // delivered by task 19). Same transaction → event and status commit together.
        outboxEventPublisher.publishOrderPacked(
                saved.getId(), saved.getOrderCode(), saved.getCustomerName(), actor.username());

        // Courier assignment is no longer enqueued here: under the role-based
        // workflow the COURIER_ASSIGN event is published by the dispatch action
        // (from Handed_To_Delivery), not immediately on pack (design §4, §6.3).
        log.debug("Order {} scanned to PACKED by {}", saved.getOrderCode(), actor.username());
        return PackingScanResponse.packed(saved);
    }

    /**
     * The result of resolving a scanned barcode: the matched order plus whether
     * the match came from a delivery partner's own barcode (QuikShipX order
     * id/AWB, or a generic/in-house courier AWB) rather than our own order code —
     * and, when so, the partner's display name + the AWB value that was scanned
     * (label redesign feature: single-barcode label). Lets the RTO scan page
     * show "scanned via <partner> — AWB <value>" per the printed barcode.
     */
    private record BarcodeMatch(OrderEntity order, boolean viaCourier, String courierName, String courierAwb) {
        static BarcodeMatch direct(OrderEntity order) {
            return new BarcodeMatch(order, false, null, null);
        }

        static BarcodeMatch viaCourier(OrderEntity order, String courierName, String awb) {
            return new BarcodeMatch(order, true, courierName, awb);
        }
    }

    /**
     * Resolves a scanned barcode to an order. Because the redesigned label prints
     * exactly one scannable barcode — the delivery partner's (name + AWB) once
     * one is allotted, else our own order code as a fallback — the packer/RTO
     * scan must resolve whichever one is actually on the parcel. Tried in order:
     * <ol>
     *   <li>our internal {@code order_code} (the fallback label / manual entry);</li>
     *   <li>the QuikShipX order id printed on published labels
     *       ({@code shipper_order_id}), or its AWB;</li>
     *   <li>a generic/in-house {@code CourierRecord}'s AWB (manually assigned
     *       courier).</li>
     * </ol>
     * Only the first match wins; an unmatched code is {@code BARCODE_NOT_RECOGNIZED}.
     */
    private static final Pattern QR_KEY_VALUE_PATTERN = Pattern.compile(
            "(?i)(?:awb|waybill|tracking(?:id|_id)?|order(?:code|_code|id|_id)?|"
                    + "shipper(?:order)?_?id|client(?:order)?_?id)[^A-Za-z0-9]+"
                    + "([A-Za-z0-9][A-Za-z0-9_-]*)");
    private static final Set<String> QR_QUERY_KEYS = Set.of(
            "awb", "waybill", "tracking", "trackingid", "tracking_id",
            "order", "ordercode", "order_code", "orderid", "order_id",
            "shipperorderid", "shipper_order_id", "clientorderid", "client_order_id");

    /**
     * Resolves the raw value emitted by a handheld/camera scanner. Most labels
     * contain the bare order code or AWB, but partner QR labels sometimes encode
     * the same value in a URL, JSON payload, or a small {@code AWB: ...} string.
     * Trying the extracted candidates keeps the RTO scan compatible with all of
     * those label formats while preserving the existing exact-value precedence.
     */
    private BarcodeMatch resolveBarcodeMatch(String barcode) {
        List<String> candidates = barcodeCandidates(barcode);

        // Prefer our own order code whenever the scan contains one. This keeps a
        // QR payload containing both a URL and an order code deterministic.
        for (String code : candidates) {
            java.util.Optional<OrderEntity> byCode = orderRepository.findByOrderCode(code);
            if (byCode.isPresent()) {
                return BarcodeMatch.direct(byCode.get());
            }
        }

        for (String code : candidates) {
            if (orderShipmentRepository != null && !code.isEmpty()) {
                java.util.Optional<com.shifa.oms.quikshipx.OrderShipment> shipment =
                        orderShipmentRepository.findByShipperOrderId(code)
                                .or(() -> orderShipmentRepository.findByAwb(code));
                if (shipment.isPresent()) {
                    java.util.Optional<OrderEntity> viaShipment =
                            orderRepository.findById(shipment.get().getOrderId());
                    if (viaShipment.isPresent()) {
                        String awb = shipment.get().getAwb() != null ? shipment.get().getAwb() : code;
                        return BarcodeMatch.viaCourier(viaShipment.get(), "QuikShipX", awb);
                    }
                }
            }

            if (courierRecordRepository != null && !code.isEmpty()) {
                java.util.Optional<com.shifa.oms.courier.CourierRecord> record =
                        courierRecordRepository.findByAwb(code);
                if (record.isPresent()) {
                    java.util.Optional<OrderEntity> viaRecord =
                            orderRepository.findById(record.get().getOrderId());
                    if (viaRecord.isPresent()) {
                        String name = null;
                        if (courierCompanyRepository != null && record.get().getCourierCompanyId() != null) {
                            name = courierCompanyRepository.findById(record.get().getCourierCompanyId())
                                    .map(com.shifa.oms.courier.CourierCompany::getName)
                                    .orElse(null);
                        }
                        return BarcodeMatch.viaCourier(viaRecord.get(), name, code);
                    }
                }
            }
        }
        throw new BarcodeNotRecognizedException(barcode == null ? "" : barcode.trim());
    }

    private static List<String> barcodeCandidates(String rawBarcode) {
        String raw = rawBarcode == null ? "" : rawBarcode.trim();
        if (raw.isEmpty()) {
            return List.of();
        }

        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        addBarcodeCandidate(candidates, raw);
        String decoded = urlDecode(raw);
        addBarcodeCandidate(candidates, decoded);

        // Query values and the final path segment cover common partner QR URLs.
        try {
            URI uri = URI.create(decoded);
            addUrlPartCandidates(candidates, uri.getQuery());
            addUrlPartCandidates(candidates, uri.getFragment());
            String path = uri.getPath();
            if (path != null) {
                String[] segments = path.split("/");
                if (segments.length > 0) {
                    addBarcodeCandidate(candidates, urlDecode(segments[segments.length - 1]));
                }
            }
        } catch (IllegalArgumentException ignored) {
            // A plain barcode is not necessarily a URI. The raw and key/value
            // candidates below still cover it safely.
        }

        Matcher matcher = QR_KEY_VALUE_PATTERN.matcher(decoded);
        while (matcher.find()) {
            addBarcodeCandidate(candidates, matcher.group(1));
        }
        return List.copyOf(candidates);
    }

    private static void addUrlPartCandidates(Set<String> candidates, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        for (String part : value.split("[&#]")) {
            int equals = part.indexOf('=');
            if (equals < 0) {
                continue;
            }
            String key = urlDecode(part.substring(0, equals)).trim().toLowerCase(java.util.Locale.ROOT);
            if (QR_QUERY_KEYS.contains(key)) {
                addBarcodeCandidate(candidates, urlDecode(part.substring(equals + 1)));
            }
        }
    }

    private static void addBarcodeCandidate(Set<String> candidates, String value) {
        if (value == null) {
            return;
        }
        String candidate = value.trim();
        while (candidate.length() >= 2
                && ((candidate.startsWith("\"") && candidate.endsWith("\""))
                || (candidate.startsWith("'") && candidate.endsWith("'"))
                || (candidate.startsWith("[") && candidate.endsWith("]")))) {
            candidate = candidate.substring(1, candidate.length() - 1).trim();
        }
        if (!candidate.isEmpty()) {
            candidates.add(candidate);
        }
    }

    private static String urlDecode(String value) {
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ignored) {
            return value;
        }
    }

    // --- Manual RTO marking (label redesign feature) -----------------------

    /**
     * Resolves a scanned order-label barcode for the RTO page without changing
     * the order, reporting whether marking it RTO is currently a legal move.
     * The frontend opens a review modal and only calls {@code /{id}/rto} after
     * the operator adds optional comments and confirms. The preview remains
     * read-only for status checks and for explaining why an order was skipped.
     *
     * @throws BarcodeNotRecognizedException when no order matches the barcode
     */
    @Transactional(readOnly = true)
    public RtoScanPreviewResponse rtoPreview(String barcode) {
        BarcodeMatch match = resolveBarcodeMatch(barcode);
        return RtoScanPreviewResponse.from(match.order(), match.viaCourier(), match.courierName(), match.courierAwb());
    }

    /**
     * Marks an eligible scanned order RTO (returned to origin), recording the
     * categorized reason and optional note supplied by the scan flow. The final
     * mutation deliberately rechecks the current state because a preview is not
     * a reservation. Manual RTO also clears customer/on-delivery dues, matching
     * the courier-driven RTO path.
     *
     * @param orderId the order to mark RTO
     * @param request the categorized reason + optional note
     * @param actor   the packing user (or admin) performing the mark
     * @return the updated order projection (now {@code RTO})
     * @throws ResourceNotFoundException when no order matches (404)
     * @throws OrderNotRtoEligibleException when the order is not in an RTO-eligible status (409)
     */
    @Transactional
    public OrderResponse markRto(Long orderId, MarkRtoRequest request, AuthPrincipal actor) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));

        if (!RTO_ELIGIBLE_STATUSES.contains(order.getOrderStatus())) {
            // Recheck after preview and surface the current status without mutation.
            throw new OrderNotRtoEligibleException(order.getOrderCode(), order.getOrderStatus());
        }

        RtoReason reason = request.reason();
        String note = trimToNull(request.note());
        order.setRtoReason(reason, note);

        // Centralized transition: authorize (role) → apply (409 on illegal) →
        // status + one history row → audit → matrix notification.
        orderWorkflowService.applyTransition(
                order, OrderStatus.RTO, Actor.user(actor, SOURCE_PACKING));

        // Match the courier-driven RTO path: the parcel is no longer collectible
        // from the customer, so clear delivery dues while preserving the invoice,
        // amount already received, remaining amount, and payment classification.
        order.applyAmounts(order.getTotalAmount(), order.getAmountReceived(),
                order.getRemainingAmount(), java.math.BigDecimal.ZERO, order.getPaymentStatus());
        order.setCustomerOutstanding(java.math.BigDecimal.ZERO);

        OrderEntity saved = orderRepository.save(order);

        // Auto-raise a sales-return record for GST/CA reporting (client request:
        // RTO should surface as a sales return in the GSTR-1 credit-note figures).
        // Best-effort/non-fatal: the RTO status change itself must never fail
        // because the return bookkeeping couldn't be created.
        if (returnService != null) {
            try {
                returnService.createAutoReturnForRto(saved.getId(), reason != null ? reason.name() : note);
            } catch (RuntimeException e) {
                log.warn("Could not auto-create a sales return for RTO order {}: {}",
                        saved.getOrderCode(), e.getMessage());
            }
        }

        log.debug("Order {} manually marked RTO by {} (reason {})",
                saved.getOrderCode(), actor.username(), reason);
        return OrderResponse.from(saved);
    }

    private boolean quikShipEnabledForCourierAssignment() {
        return quikShipXProperties == null || quikShipXProperties.isEnabled();
    }

    /**
     * Hands a packed order over to the delivery courier: transitions
     * {@code PACKED → HANDED_TO_DELIVERY} through the shared
     * {@link OrderWorkflowService} (Req 9.2, 9.3), recording one
     * {@code status_history} row and an audit entry (Req 9.6) and firing the
     * {@code HANDED_TO_DELIVERY} matrix notification (ADMIN in-app, Req 9.7).
     *
     * @param orderId the order to hand over
     * @param actor   the packing user (or admin) performing the handover
     * @return the updated order projection (now {@code HANDED_TO_DELIVERY})
     * @throws ResourceNotFoundException when no order matches (404)
     * @throws OrderNotHandoverableException when the order is not {@code PACKED} (409)
     */
    @Transactional
    public OrderResponse handover(Long orderId, AuthPrincipal actor, HandoverRequest request) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));

        if (order.getOrderStatus() != OrderStatus.PACKED) {
            // Surface the current status without mutating the order (Req 9.4).
            throw new OrderNotHandoverableException(order.getOrderCode(), order.getOrderStatus());
        }

        // Capture who the order was handed to (product-audit §4.3), when supplied,
        // plus the optional in-house vehicle / transport reference (V63) — for an
        // in-house delivery there is no courier AWB, so the handover name +
        // vehicle number are what identify the shipment.
        if (request != null) {
            order.setHandoverDetails(
                    trimToNull(request.handoverName()), trimToNull(request.handoverPhone()));
            String vehicle = trimToNull(request.vehicleNumber());
            if (vehicle != null) {
                order.setVehicleNumber(vehicle);
            }
        }

        // Centralized transition: authorize (role) → apply (409 on illegal) →
        // status + one history row → audit → matrix notification.
        orderWorkflowService.applyTransition(
                order, OrderStatus.HANDED_TO_DELIVERY, Actor.user(actor, SOURCE_PACKING));
        OrderEntity saved = orderRepository.save(order);

        // Packing-workflow redesign: handover is the single step out of the packing
        // queues (the separate "dispatch" queue was removed). For a COURIER order we
        // now enqueue courier assignment right here, so the order advances
        // HANDED_TO_DELIVERY → COURIER_ASSIGNED ("Ready For Pickup") out-of-band and
        // shows up in the auto "QuickShip Status" section. An IN-HOUSE order has no
        // courier partner, so it stays HANDED_TO_DELIVERY and the team advances it
        // manually from the "In-House Deliveries" section.
        if (saved.usesCourier() && quikShipEnabledForCourierAssignment()) {
            outboxEventPublisher.publishCourierAssign(saved.getId(), saved.getOrderCode());
            log.debug("Order {} handed over + courier assignment enqueued by {}",
                    saved.getOrderCode(), actor.username());
        } else if (saved.usesCourier()) {
            log.debug("Order {} handed over while QuikShipX is disabled; no courier assignment enqueued",
                    saved.getOrderCode());
        } else {
            log.debug("Order {} handed to in-house/store delivery by {}", saved.getOrderCode(), actor.username());
        }
        return OrderResponse.from(saved);
    }

    /**
     * Dispatches a handed-over order by enqueuing the {@code COURIER_ASSIGN}
     * outbox event (Req 10.1). The {@link com.shifa.oms.courier.OutboxCourierDrainer}
     * → {@code CourierAssignmentService.assignForOrder} (gated on
     * {@code HANDED_TO_DELIVERY}) then requests the AWB/label out-of-band and
     * advances {@code HANDED_TO_DELIVERY → COURIER_ASSIGNED}, so a slow courier
     * never blocks the dispatch action. The order itself is left in
     * {@code HANDED_TO_DELIVERY} synchronously.
     *
     * @param orderId the order to dispatch
     * @param actor   the packing user (or admin) performing the dispatch
     * @return the order projection (still {@code HANDED_TO_DELIVERY})
     * @throws ResourceNotFoundException when no order matches (404)
     * @throws OrderNotDispatchableException when the order is not {@code HANDED_TO_DELIVERY} (409)
     */
    @Transactional
    public OrderResponse dispatch(Long orderId, AuthPrincipal actor) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));

        if (order.getOrderStatus() != OrderStatus.HANDED_TO_DELIVERY) {
            // Surface the current status without mutating the order.
            throw new OrderNotDispatchableException(order.getOrderCode(), order.getOrderStatus());
        }

        // Enqueue courier AWB assignment out-of-band only when the QuikShipX
        // integration is enabled. The local profile otherwise must not call even
        // the deterministic mock courier because it generates fake AWBs.
        if (quikShipEnabledForCourierAssignment()) {
            outboxEventPublisher.publishCourierAssign(order.getId(), order.getOrderCode());
        } else {
            log.debug("Order {} dispatch skipped courier assignment because QuikShipX is disabled",
                    order.getOrderCode());
        }

        log.debug("Order {} dispatched (courier assignment enqueued) by {}",
                order.getOrderCode(), actor.username());
        return OrderResponse.from(order);
    }

    /**
     * The daily pick-list / packing manifest (enhancement): aggregates every
     * product needed across all orders awaiting packing ({@code Label_Generated})
     * into one sheet, sorted by total quantity descending — the packer picks the
     * highest-volume items first, once per product, instead of walking the stock
     * room per order.
     */
    @Transactional(readOnly = true)
    public PickListResponse pickList() {
        List<OrderEntity> orders = orderRepository.findByOrderStatusOrderByCreatedAtDesc(OrderStatus.LABEL_GENERATED);

        // Aggregate quantity + distinct-order-count per product id (falling back to
        // the snapshotted product name as the key for line-less/legacy products
        // with a null productId, so they still surface on the sheet).
        Map<Object, Integer> qtyByKey = new java.util.LinkedHashMap<>();
        Map<Object, Integer> orderCountByKey = new java.util.LinkedHashMap<>();
        Map<Object, String> nameByKey = new java.util.LinkedHashMap<>();
        for (OrderEntity order : orders) {
            Set<Object> keysInThisOrder = new HashSet<>();
            for (var item : order.getLineItems()) {
                Object key = item.getProductId() != null ? item.getProductId() : item.getProductName();
                qtyByKey.merge(key, item.getQuantity(), Integer::sum);
                nameByKey.putIfAbsent(key, item.getProductName());
                if (keysInThisOrder.add(key)) {
                    orderCountByKey.merge(key, 1, Integer::sum);
                }
            }
        }

        Map<Long, String> skusByProductId = resolveSkus(qtyByKey.keySet());

        List<PickListResponse.PickListLine> lines = qtyByKey.entrySet().stream()
                .map(e -> {
                    Object key = e.getKey();
                    Long productId = key instanceof Long id ? id : null;
                    return new PickListResponse.PickListLine(
                            productId,
                            nameByKey.get(key),
                            productId != null ? skusByProductId.get(productId) : null,
                            e.getValue(),
                            orderCountByKey.getOrDefault(key, 0));
                })
                .sorted(java.util.Comparator.comparingInt(PickListResponse.PickListLine::totalQuantity).reversed())
                .toList();

        return new PickListResponse(orders.size(), lines);
    }

    /**
     * Statuses of an order that is still on the packing team's table: approved or waiting to be
     * packed, or packed and waiting to be handed over. Handing the parcel to the delivery partner
     * moves it to {@code HANDED_TO_DELIVERY}, which takes it off the checklist; everything after
     * that is tracked on the Packing page's status sections, not on a sheet to pack from.
     */
    private static final Set<OrderStatus> CHECKLIST_STATUSES = EnumSet.of(
            OrderStatus.APPROVED, OrderStatus.LABEL_GENERATED, OrderStatus.PACKED);

    /** Sentinels for "no date limit"; keeps the checklist query free of null parameters. */
    private static final LocalDateTime NO_LOWER_LIMIT = LocalDateTime.of(2000, 1, 1, 0, 0);
    private static final LocalDateTime NO_UPPER_LIMIT = LocalDateTime.of(2100, 1, 1, 0, 0);

    /**
     * The printable packing checklist: every order not yet handed to the delivery partner, oldest
     * punched first, optionally limited to the orders punched in a period (Today, Yesterday, a
     * custom range, and so on). {@link PerformancePeriod#OVERALL} applies no date limit, which is
     * the "everything still outstanding" sheet.
     *
     * @throws com.shifa.oms.common.ValidationException for a custom range with a missing day or an
     *                                                  end before its start
     */
    @Transactional(readOnly = true)
    public PackingChecklistResponse checklist(PerformancePeriod period, LocalDate customFrom, LocalDate customTo) {
        return checklist(period, customFrom, customTo, LocalDate.now(PerformancePeriod.BUSINESS_ZONE));
    }

    /** As {@link #checklist(PerformancePeriod, LocalDate, LocalDate)} with an explicit "today" (tests). */
    PackingChecklistResponse checklist(PerformancePeriod period, LocalDate customFrom, LocalDate customTo,
                                       LocalDate today) {
        PerformancePeriod.Window window = period.resolve(today, customFrom, customTo);
        List<OrderEntity> orders = orderRepository.findChecklistOrders(
                CHECKLIST_STATUSES,
                window.from() != null ? window.from() : NO_LOWER_LIMIT,
                window.to() != null ? window.to() : NO_UPPER_LIMIT);

        List<PackingChecklistResponse.Row> rows = orders.stream().map(PackingService::checklistRow).toList();
        int totalUnits = rows.stream()
                .flatMap(row -> row.items().stream())
                .mapToInt(PackingChecklistResponse.Item::quantity)
                .sum();

        return new PackingChecklistResponse(
                period == PerformancePeriod.OVERALL ? "All pending" : period.label(),
                window.firstDay(),
                window.lastDay(),
                rows.size(),
                totalUnits,
                rows);
    }

    private static PackingChecklistResponse.Row checklistRow(OrderEntity order) {
        String city = order.getCity() == null ? "" : order.getCity().trim();
        String country = order.getCountry() == null ? "" : order.getCountry().trim();
        // An order shipped outside India has no city on file: show the country so the cell is never empty.
        String location = !city.isBlank() ? city : country;
        String note = order.getNotes() == null || order.getNotes().isBlank() ? null : order.getNotes().trim();
        List<PackingChecklistResponse.Item> items = order.getLineItems().stream()
                .map(line -> new PackingChecklistResponse.Item(line.getProductName(), line.getQuantity()))
                .toList();
        return new PackingChecklistResponse.Row(
                order.getId(),
                order.getOrderCode(),
                order.getCreatedAt(),
                order.getCustomerName(),
                order.getCustomerMobile(),
                location,
                order.getOrderStatus() == OrderStatus.PACKED ? "PACKED" : "TO_PACK",
                note,
                items);
    }

    private Map<Long, String> resolveSkus(Set<Object> keys) {
        if (productRepository == null) {
            return Map.of();
        }
        List<Long> productIds = keys.stream()
                .filter(Long.class::isInstance)
                .map(Long.class::cast)
                .toList();
        if (productIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> skus = new HashMap<>();
        for (Product p : productRepository.findAllById(productIds)) {
            skus.put(p.getId(), p.getSku());
        }
        return skus;
    }

    /**
     * Sets how many boxes an order ships in (product-audit §4.2 — multi-pack).
     * Additive: it only records the count so the label print can produce one
     * copy per box; the order status is unchanged.
     *
     * @param orderId the order to update
     * @param count   the number of boxes (1–50, validated at the DTO layer)
     * @return the updated order projection
     */
    @Transactional
    public OrderResponse setPackageCount(Long orderId, int count) {
        OrderEntity order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + orderId + " does not exist."));
        order.setPackageCount(count);
        OrderEntity saved = orderRepository.save(order);
        log.debug("Order {} package count set to {}", saved.getOrderCode(), saved.getPackageCount());
        return OrderResponse.from(saved);
    }

    /** Trims a string and returns null when the result is empty/blank. */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
