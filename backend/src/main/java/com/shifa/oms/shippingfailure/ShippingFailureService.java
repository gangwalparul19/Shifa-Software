package com.shifa.oms.shippingfailure;

import com.shifa.oms.auth.User;
import com.shifa.oms.auth.UserRepository;
import com.shifa.oms.common.PageRequests;
import com.shifa.oms.common.PageResponse;
import com.shifa.oms.order.OrderEntity;
import com.shifa.oms.order.OrderRepository;
import com.shifa.oms.performance.PerformancePeriod;
import com.shifa.oms.shippingfailure.dto.ShippingFailuresResponse;
import com.shifa.oms.shippingfailure.dto.ShippingFailuresResponse.Row;
import com.shifa.oms.statemachine.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Read model behind the admin "Shipping failures" page: the QuikShip courier orders whose shipment
 * could not be booked, optionally narrowed to those that failed in a chosen period.
 *
 * <p>The meaning of "open failure" lives in one place ({@code ShippingFailures}), shared with the
 * dashboard tile, the Exception Center and the owner snapshot, so the numbers always agree. Moving an
 * order out of the list is done by {@code BulkOrderService#bulkMoveFailedShipmentsToInHouse}.
 */
@Service
public class ShippingFailureService {

    private final OrderRepository orderRepository;
    private final UserRepository userRepository;

    public ShippingFailureService(OrderRepository orderRepository, UserRepository userRepository) {
        this.orderRepository = orderRepository;
        this.userRepository = userRepository;
    }

    /**
     * One page of the failures that happened in the period ({@link PerformancePeriod#OVERALL} = every
     * open failure), with the all-dates open total alongside.
     *
     * @throws com.shifa.oms.common.ValidationException for a custom range with a missing day or an end
     *                                                  before its start
     */
    @Transactional(readOnly = true)
    public ShippingFailuresResponse list(PerformancePeriod period, LocalDate from, LocalDate to,
                                         Integer page, Integer size) {
        PerformancePeriod.Window window =
                period.resolve(LocalDate.now(PerformancePeriod.BUSINESS_ZONE), from, to);
        // The queries carry their own ordering, so the page request only supplies the page and size.
        Pageable pageable = PageRequests.of(page, size, null, Map.of(), Sort.unsorted());

        Page<OrderEntity> found = window.unbounded()
                ? orderRepository.findOpenShippingFailures(pageable)
                : orderRepository.findOpenShippingFailuresBetween(window.from(), window.to(), pageable);

        Map<Long, String> salespeople = salespersonNames(found.getContent());
        PageResponse<Row> rows = PageResponse.of(found, order -> toRow(order, salespeople));

        return new ShippingFailuresResponse(
                period.name(),
                window.unbounded() ? "All open" : window.label(),
                window.firstDay(),
                window.lastDay(),
                orderRepository.countOpenShippingFailures(),
                rows);
    }

    private static Row toRow(OrderEntity order, Map<Long, String> salespeople) {
        OrderStatus status = order.getOrderStatus();
        return new Row(
                order.getId(),
                order.getOrderCode(),
                order.getCreatedAt(),
                order.getQuikShipXFailedAt() != null ? order.getQuikShipXFailedAt() : order.getUpdatedAt(),
                order.getCustomerName(),
                order.getCustomerMobile(),
                order.getCity(),
                order.getState(),
                order.getPostalCode(),
                order.getTotalAmount(),
                order.getCustomerOutstanding(),
                status,
                status == OrderStatus.HANDED_TO_DELIVERY ? "HANDED_OVER" : "IN_PACKING",
                order.getSource(),
                order.getCreatedBy() == null ? null : salespeople.get(order.getCreatedBy()),
                order.getQuikShipXFailureReason());
    }

    /** One batched lookup of who punched each order on the page (no N+1). */
    private Map<Long, String> salespersonNames(Iterable<OrderEntity> orders) {
        Set<Long> ids = new HashSet<>();
        for (OrderEntity order : orders) {
            if (order.getCreatedBy() != null) {
                ids.add(order.getCreatedBy());
            }
        }
        Map<Long, String> names = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return names;
        }
        for (User user : userRepository.findAllById(ids)) {
            String name = user.getFullName() != null && !user.getFullName().isBlank()
                    ? user.getFullName() : user.getUsername();
            names.put(user.getId(), name);
        }
        return names;
    }
}
