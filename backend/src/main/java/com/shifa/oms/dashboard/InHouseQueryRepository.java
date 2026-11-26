package com.shifa.oms.dashboard;

import com.shifa.oms.order.OrderEntity;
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

    /** Count, COD value and oldest order of the in-house orders in each of the given statuses. */
    @Query("select o.orderStatus as orderStatus, count(o) as orderCount, sum(o.codAmount) as codAmount,"
            + " sum(o.customerOutstanding) as outstandingAmount, min(o.createdAt) as oldestCreatedAt"
            + " from OrderEntity o where " + IN_HOUSE_ORDER
            + " and o.orderStatus in :statuses group by o.orderStatus")
    List<StageRow> stageTotals(@Param("statuses") Collection<OrderStatus> statuses);

    /**
     * Unsettled COD receivables whose order is an in-house order: cash the delivery
     * team has collected that has not yet been settled by the accountant. A receivable
     * has no courier here, but a missing courier does not prove in-house (QuikShipX
     * catch-ups also leave it empty), so the order's own delivery method decides.
     */
    @Query("select count(r) as receivableCount, coalesce(sum(r.amount), 0) as amount,"
            + " min(r.createdAt) as oldestCreatedAt"
            + " from ReceivableEntity r, OrderEntity o"
            + " where o.id = r.orderId and o.active = true and " + IN_HOUSE_ORDER
            + " and r.type = com.shifa.oms.reconciliation.domain.ReceivableType.COD_RECEIVABLE"
            + " and r.settled = false")
    UnsettledRow unsettledCod();

    /** As {@link #unsettledCod()} but only receivables created before {@code cutoff} (past the SLA). */
    @Query("select count(r) as receivableCount, coalesce(sum(r.amount), 0) as amount,"
            + " min(r.createdAt) as oldestCreatedAt"
            + " from ReceivableEntity r, OrderEntity o"
            + " where o.id = r.orderId and o.active = true and " + IN_HOUSE_ORDER
            + " and r.type = com.shifa.oms.reconciliation.domain.ReceivableType.COD_RECEIVABLE"
            + " and r.settled = false and r.createdAt < :cutoff")
    UnsettledRow unsettledCodCreatedBefore(@Param("cutoff") LocalDateTime cutoff);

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
