package com.shifa.oms.counter;

import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.Role;
import com.shifa.oms.auth.User;
import com.shifa.oms.auth.UserRepository;
import com.shifa.oms.common.ResourceNotFoundException;
import com.shifa.oms.counter.dto.CounterCollectionRow;
import com.shifa.oms.counter.dto.CounterOrderDetail;
import com.shifa.oms.counter.dto.CounterOrderRow;
import com.shifa.oms.counter.dto.CounterQueueResponse;
import com.shifa.oms.counter.dto.CounterTodayResponse;
import com.shifa.oms.order.OrderEntity;
import com.shifa.oms.order.OrderLineItem;
import com.shifa.oms.order.OrderPayment;
import com.shifa.oms.order.OrderRepository;
import com.shifa.oms.order.OrderService;
import com.shifa.oms.order.OrderSource;
import com.shifa.oms.order.PaymentVerificationStatus;
import com.shifa.oms.order.dto.CollectBalanceRequest;
import com.shifa.oms.order.dto.OrderPaymentResponse;
import com.shifa.oms.statemachine.OrderStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The POS counter: lists the POS (store-pickup) orders that still have a balance to collect,
 * shows one of them, takes a balance payment, and tallies what was collected today.
 *
 * <p>This is the ONLY door the POS receptionist has to order data. It deliberately does not reuse
 * the general order endpoints, whose scope rules treat an unknown role as unscoped; every method
 * here is limited to POS orders ({@link OrderSource#STORE}), and a non-POS order is reported as
 * not found. The money rules themselves live in
 * {@link OrderService#collectCounterBalance} so there is exactly one implementation of them.
 */
@Service
public class CounterService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    private final Clock clock = Clock.system(BUSINESS_ZONE);
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final CounterQueryRepository queryRepository;
    private final UserRepository userRepository;

    public CounterService(OrderRepository orderRepository,
                          OrderService orderService,
                          CounterQueryRepository queryRepository,
                          UserRepository userRepository) {
        this.orderRepository = orderRepository;
        this.orderService = orderService;
        this.queryRepository = queryRepository;
        this.userRepository = userRepository;
    }

    /** POS orders waiting at the counter, newest first. */
    @Transactional(readOnly = true)
    public CounterQueueResponse queue() {
        List<OrderEntity> held = orderRepository.findBySourceAndOrderStatusOrderByCreatedAtDesc(
                OrderSource.STORE, OrderStatus.PENDING_ADMIN_APPROVAL);
        Map<Long, String> names = salespersonNames(held);

        List<CounterOrderRow> awaitingBalance = new ArrayList<>();
        List<CounterOrderRow> awaitingCheck = new ArrayList<>();
        BigDecimal totalDue = BigDecimal.ZERO;
        for (OrderEntity order : held) {
            BigDecimal due = balanceDue(order);
            if (due.signum() > 0) {
                awaitingBalance.add(row(order, names, due));
                totalDue = totalDue.add(due);
            } else if (order.getPaymentVerificationStatus() == PaymentVerificationStatus.PENDING) {
                awaitingCheck.add(row(order, names, BigDecimal.ZERO));
            }
        }
        return new CounterQueueResponse(awaitingBalance, totalDue, awaitingCheck);
    }

    /**
     * One POS order. A receptionist may open an order only while it is still waiting at the
     * counter; an admin may open any POS order. Anything else is reported as not found.
     */
    @Transactional(readOnly = true)
    public CounterOrderDetail detail(Long id, AuthPrincipal actor) {
        return toDetail(loadStoreOrder(id, actor));
    }

    /** Takes a payment against a POS order's balance and returns the order as it now stands. */
    @Transactional
    public CounterOrderDetail collect(Long id, CollectBalanceRequest request, AuthPrincipal collector) {
        orderService.collectCounterBalance(id, request, collector);
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        return toDetail(order);
    }

    /** The day-end tally: a receptionist sees their own collections, an admin sees everyone's. */
    @Transactional(readOnly = true)
    public CounterTodayResponse today(AuthPrincipal actor) {
        LocalDate today = LocalDate.now(clock);
        LocalDateTime from = today.atStartOfDay();
        boolean all = actor.role() == Role.ADMIN;
        List<CounterCollectionRow> rows = queryRepository.collectionsBetween(
                from, from.plusDays(1), all, all ? -1L : actor.userId());

        BigDecimal total = BigDecimal.ZERO;
        Map<String, BigDecimal> amountByMethod = new LinkedHashMap<>();
        Map<String, Integer> countByMethod = new HashMap<>();
        for (CounterCollectionRow row : rows) {
            BigDecimal amount = row.amount() == null ? BigDecimal.ZERO : row.amount();
            total = total.add(amount);
            String method = row.paymentMethod() == null || row.paymentMethod().isBlank()
                    ? "UNKNOWN" : row.paymentMethod();
            amountByMethod.merge(method, amount, BigDecimal::add);
            countByMethod.merge(method, 1, Integer::sum);
        }
        List<CounterTodayResponse.MethodTotal> byMethod = amountByMethod.entrySet().stream()
                .map(e -> new CounterTodayResponse.MethodTotal(e.getKey(), e.getValue(), countByMethod.get(e.getKey())))
                .sorted(Comparator.comparing(CounterTodayResponse.MethodTotal::amount).reversed())
                .toList();
        return new CounterTodayResponse(today, all ? "ALL" : "ME", total, rows.size(), byMethod, rows);
    }

    // --- helpers -------------------------------------------------------------

    private OrderEntity loadStoreOrder(Long id, AuthPrincipal actor) {
        OrderEntity order = orderRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Order " + id + " does not exist."));
        boolean admin = actor != null && actor.role() == Role.ADMIN;
        boolean visible = order.getSource() == OrderSource.STORE
                && (admin || order.getOrderStatus() == OrderStatus.PENDING_ADMIN_APPROVAL);
        if (!visible) {
            throw new ResourceNotFoundException("Order " + id + " does not exist.");
        }
        return order;
    }

    private CounterOrderRow row(OrderEntity order, Map<Long, String> names, BigDecimal due) {
        return new CounterOrderRow(
                order.getId(), order.getOrderCode(), order.getCustomerName(), order.getCustomerMobile(),
                order.getTotalAmount(), order.getAmountReceived(), due,
                order.getPaymentStatus() == null ? null : order.getPaymentStatus().name(),
                order.getPaymentVerificationStatus() == null ? null : order.getPaymentVerificationStatus().name(),
                order.getCreatedAt(),
                order.getCreatedBy() == null ? null : names.get(order.getCreatedBy()),
                itemsSummary(order),
                order.getPayments().stream().anyMatch(OrderPayment::isCounterCollection));
    }

    private CounterOrderDetail toDetail(OrderEntity order) {
        Map<Long, String> names = salespersonNames(List.of(order));
        BigDecimal subtotal = BigDecimal.ZERO;
        List<CounterOrderDetail.Line> lines = new ArrayList<>();
        for (OrderLineItem item : order.getLineItems()) {
            lines.add(new CounterOrderDetail.Line(
                    item.getProductName(), item.getQuantity(), item.getRate(), item.getLineTotal()));
            subtotal = subtotal.add(item.getLineTotal() == null ? BigDecimal.ZERO : item.getLineTotal());
        }
        List<OrderPaymentResponse> payments = order.getPayments().stream()
                .sorted(Comparator.comparing(OrderPayment::getId, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(OrderPaymentResponse::from)
                .toList();
        return new CounterOrderDetail(
                order.getId(), order.getOrderCode(), order.getOrderStatus().name(),
                order.getOrderStatus() == OrderStatus.CLOSED,
                order.getCustomerName(), order.getCustomerMobile(), order.getNotes(),
                subtotal, order.getDiscountAmount(), order.getTotalAmount(), order.getAmountReceived(),
                balanceDue(order),
                order.getPaymentStatus() == null ? null : order.getPaymentStatus().name(),
                order.getPaymentVerificationStatus() == null ? null : order.getPaymentVerificationStatus().name(),
                order.getCreatedAt(),
                order.getCreatedBy() == null ? null : names.get(order.getCreatedBy()),
                lines, payments);
    }

    private static BigDecimal balanceDue(OrderEntity order) {
        BigDecimal remaining = order.getRemainingAmount();
        return remaining == null || remaining.signum() < 0 ? BigDecimal.ZERO : remaining;
    }

    private static String itemsSummary(OrderEntity order) {
        StringBuilder summary = new StringBuilder();
        for (OrderLineItem item : order.getLineItems()) {
            if (summary.length() > 0) {
                summary.append(", ");
            }
            summary.append(item.getProductName()).append(" x").append(item.getQuantity());
            if (summary.length() > 140) {
                return summary.substring(0, 137) + "...";
            }
        }
        return summary.toString();
    }

    /** Full name (else username) of whoever rang each order up, resolved in one query. */
    private Map<Long, String> salespersonNames(List<OrderEntity> orders) {
        Set<Long> ids = new HashSet<>();
        for (OrderEntity order : orders) {
            if (order.getCreatedBy() != null) {
                ids.add(order.getCreatedBy());
            }
        }
        Map<Long, String> names = new HashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (User user : userRepository.findAllById(ids)) {
            names.put(user.getId(), user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName() : user.getUsername());
        }
        return names;
    }
}
