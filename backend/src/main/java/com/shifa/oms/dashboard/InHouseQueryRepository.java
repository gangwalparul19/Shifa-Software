package com.shifa.oms.dashboard;

import com.shifa.oms.order.OrderEntity;
import com.shifa.oms.order.ShippingFailures;
import com.shifa.oms.statemachine.OrderStatus;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * Read-only SQL aggregates behind the live in-house ("Ishika Enterprise") delivery
 * tracker on the admin dashboard.
 *
 * <p>"In-house" here is the SQL form of {@code DeliveryPartner.IN_HOUSE}: the order is
 * neither a QuikShipX courier order nor a POS sale (by delivery method, or by a store
 * source). The Orders-list <em>Delivery partner</em> filter and the delivery-partner
 * widget use the same rule, so a figure here is the number of rows its drill-down
 * link opens. JPQL on {@link OrderEntity}, so the soft-delete restriction hides
 * deleted orders.
 */
public interface InHouseQueryRepository extends Repository<OrderEntity, Long> {

    /** The in-house predicate, alias {@code o} (see the class note). Keep in step with DeliveryPartner. */
    String IN_HOUSE_ORDER =
            "o.deliveryMethod not in (com.shifa.oms.order.DeliveryMethod.QUIKSHIPX,"
                    + " com.shifa.oms.order.DeliveryMethod.STORE_PICKUP)"
                    + " and o.source <> com.shifa.oms.order.OrderSource.STORE";

    /**
     * Count, COD value and oldest order of the in-house orders in each of the given statuses, for the
     * orders placed in {@code [from, to)}. "Overall" passes a window wide enough to hold every order.
     */
    @Query("select o.orderStatus as orderStatus, count(o) as orderCount, sum(o.codAmount) as codAmount,"
            + " sum(o.customerOutstanding) as outstandingAmount, min(o.createdAt) as oldestCreatedAt"
            + " from OrderEntity o where " + IN_HOUSE_ORDER
            + " and o.orderStatus in :statuses and o.createdAt >= :from and o.createdAt < :to"
            + " group by o.orderStatus")
    List<StageRow> stageTotals(@Param("statuses") Collection<OrderStatus> statuses,
                               @Param("from") LocalDateTime from,
                               @Param("to") LocalDateTime to);

    /**
     * Unsettled COD receivables whose order is an in-house order placed in {@code [from, to)}: cash
     * the delivery team has collected that has not yet been settled by the accountant. A receivable
     * has no courier here, but a missing courier does not prove in-house (QuikShipX
     * catch-ups also leave it empty), so the order's own delivery method decides.
     */
    @Query("select count(r) as receivableCount, coalesce(sum(r.amount), 0) as amount,"
            + " min(r.createdAt) as oldestCreatedAt"
            + " from ReceivableEntity r, OrderEntity o"
            + " where o.id = r.orderId and o.active = true and " + IN_HOUSE_ORDER
            + " and r.type = com.shifa.oms.reconciliation.domain.ReceivableType.COD_RECEIVABLE"
            + " and r.settled = false and o.createdAt >= :from and o.createdAt < :to")
    UnsettledRow unsettledCod(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** As {@link #unsettledCod} but only receivables created before {@code cutoff} (past the SLA). */
    @Query("select count(r) as receivableCount, coalesce(sum(r.amount), 0) as amount,"
            + " min(r.createdAt) as oldestCreatedAt"
            + " from ReceivableEntity r, OrderEntity o"
            + " where o.id = r.orderId and o.active = true and " + IN_HOUSE_ORDER
            + " and r.type = com.shifa.oms.reconciliation.domain.ReceivableType.COD_RECEIVABLE"
            + " and r.settled = false and r.createdAt < :cutoff"
            + " and o.createdAt >= :from and o.createdAt < :to")
    UnsettledRow unsettledCodCreatedBefore(@Param("cutoff") LocalDateTime cutoff,
                                           @Param("from") LocalDateTime from,
                                           @Param("to") LocalDateTime to);

    /**
     * QuikShip orders with an open shipping failure that was first flagged in {@code [from, to)} (see
     * {@link ShippingFailures}). These are not in-house orders yet; they are the ones waiting to be
     * moved to in-house, which is why the dashboard shows them beside this card.
     */
    @Query("select count(o) from OrderEntity o where " + ShippingFailures.OPEN
            + " and " + ShippingFailures.FAILED_AT + " >= :from and " + ShippingFailures.FAILED_AT + " < :to")
    long openShippingFailuresBetween(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Every open shipping failure, whenever it happened. */
    @Query("select count(o) from OrderEntity o where " + ShippingFailures.OPEN)
    long openShippingFailures();

    interface StageRow {
        OrderStatus getOrderStatus();

        Long getOrderCount();

        BigDecimal getCodAmount();

        BigDecimal getOutstandingAmount();

        LocalDateTime getOldestCreatedAt();
    }

    interface UnsettledRow {
        Long getReceivableCount();

        BigDecimal getAmount();

        LocalDateTime getOldestCreatedAt();
    }
}
