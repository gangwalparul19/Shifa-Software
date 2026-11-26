package com.shifa.oms.order;

import com.shifa.oms.common.ValidationException;
import com.shifa.oms.statemachine.OrderStatus;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * The fulfilment-side narrowing of the Orders list, bundled so the list and
 * export methods take one extra argument instead of two more positional ones of
 * easily-confused types.
 *
 * @param deliveryPartner only orders fulfilled by this partner (null = every partner)
 * @param statuses        only orders in one of these exact statuses (null or empty = every status).
 *                        Independent of, and AND-combined with, the coarse status group.
 */
public record OrderFulfilmentFilter(DeliveryPartner deliveryPartner, Collection<OrderStatus> statuses) {

    /** No fulfilment filtering. */
    public static final OrderFulfilmentFilter NONE = new OrderFulfilmentFilter(null, null);

    /** Whether a set of exact statuses was asked for. */
    public boolean hasStatuses() {
        return statuses != null && !statuses.isEmpty();
    }

    /**
     * Builds the filter from the raw request parameters. Both are strict: an
     * unknown partner or status is a 400, never a silently wider list, so a typo in
     * a deep link cannot be mistaken for "every order".
     *
     * @param deliveryPartner {@code QUIKSHIPX}, {@code IN_HOUSE} or {@code POS}; blank = any
     * @param statuses        comma-separated exact order statuses; blank = any
     */
    public static OrderFulfilmentFilter parse(String deliveryPartner, String statuses) {
        DeliveryPartner partner = DeliveryPartner.parse(deliveryPartner);
        Set<OrderStatus> exact = parseStatuses(statuses);
        if (partner == null && exact.isEmpty()) {
            return NONE;
        }
        return new OrderFulfilmentFilter(partner, exact);
    }

    private static Set<OrderStatus> parseStatuses(String raw) {
        Set<OrderStatus> result = EnumSet.noneOf(OrderStatus.class);
        if (raw == null || raw.isBlank()) {
            return result;
        }
        for (String part : raw.split(",")) {
            String name = part.trim();
            if (name.isEmpty()) {
                continue;
            }
            try {
                result.add(OrderStatus.valueOf(name.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw new ValidationException("Unknown order status '" + name + "'.");
            }
        }
        return result;
    }
}
