package com.shifa.oms.order;

import com.shifa.oms.statemachine.OrderStatus;

import java.util.EnumSet;
import java.util.Set;

/**
 * The single definition of an <em>open shipping failure</em>: a QuikShip courier order whose shipment
 * could not be booked, and which is still somewhere the admin can still act on it.
 *
 * <p>The dashboard tile, the Shipping failures page, the Exception Center and the owner snapshot all
 * use this one rule, so their numbers cannot disagree.
 *
 * <ul>
 *   <li>the order is a courier (QuikShipX) order and not soft-deleted;</li>
 *   <li>it carries a recorded failure reason ({@code quikshipx_failure_reason});</li>
 *   <li>it is not yet with the courier: {@link #MOVABLE_STATUSES}. Once an order is dispatched or
 *       later, the courier has it and a leftover failure reason is stale, so it is not counted.</li>
 * </ul>
 *
 * <p>{@link #OPEN} is the JPQL form of the same rule (alias {@code o}); keep it in step with
 * {@link #MOVABLE_STATUSES}.
 */
public final class ShippingFailures {

    private ShippingFailures() {
    }

    /** The statuses in which a failed courier order can still be moved to in-house delivery. */
    public static final Set<OrderStatus> MOVABLE_STATUSES = EnumSet.of(
            OrderStatus.APPROVED,
            OrderStatus.LABEL_GENERATED,
            OrderStatus.PACKED,
            OrderStatus.HANDED_TO_DELIVERY);

    /** The JPQL predicate for an open shipping failure on {@code OrderEntity o}. */
    public static final String OPEN =
            "o.deliveryMethod = com.shifa.oms.order.DeliveryMethod.QUIKSHIPX"
                    + " and o.quikShipXFailureReason is not null"
                    + " and o.orderStatus in (com.shifa.oms.statemachine.OrderStatus.APPROVED,"
                    + " com.shifa.oms.statemachine.OrderStatus.LABEL_GENERATED,"
                    + " com.shifa.oms.statemachine.OrderStatus.PACKED,"
                    + " com.shifa.oms.statemachine.OrderStatus.HANDED_TO_DELIVERY)";

    /**
     * When the failure happened, as a JPQL expression. Falls back to the last change of the order for
     * a row that somehow has no failure time, so a failure never disappears from a dated view.
     */
    public static final String FAILED_AT = "coalesce(o.quikShipXFailedAt, o.updatedAt)";
}
