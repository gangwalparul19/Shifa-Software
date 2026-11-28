package com.shifa.oms.courier;

import com.shifa.oms.statemachine.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * Spring Data repository for {@link CourierRecord} rows.
 *
 * <p>Lookups by order back assignment (one record per order) and the customer
 * tracking view; lookups by AWB back the tracking webhook (Req 13.1, 13.2); the
 * in-flight finder feeds the scheduled poll fallback that reconciles missed
 * webhooks.
 */
public interface CourierRecordRepository extends JpaRepository<CourierRecord, Long> {

    /** The courier record for an order, if one exists. */
    Optional<CourierRecord> findByOrderId(Long orderId);

    /** All courier records for the given order ids (batch load, avoids N+1). */
    List<CourierRecord> findByOrderIdIn(java.util.Collection<Long> orderIds);

    /** The courier record bearing an AWB, if one exists (webhook/poll lookup). */
    Optional<CourierRecord> findByAwb(String awb);

    /** All records that have an AWB assigned (every shipment ever made; prefer {@link #findStillInTransit}). */
    List<CourierRecord> findByAwbIsNotNull();

    /**
     * Records with an AWB whose order has not reached a final status. This is what the poll fallback
     * needs: asking the courier about parcels that were delivered or cancelled months ago just burns
     * calls, and the set grows with every shipment ever made.
     */
    @org.springframework.data.jpa.repository.Query("""
            SELECT r FROM CourierRecord r
            WHERE r.awb IS NOT NULL
              AND EXISTS (SELECT 1 FROM OrderEntity o
                          WHERE o.id = r.orderId AND o.orderStatus NOT IN :finalStatuses)
            ORDER BY r.id
            """)
    List<CourierRecord> findStillInTransit(
            @org.springframework.data.repository.query.Param("finalStatuses")
            java.util.Collection<OrderStatus> finalStatuses);

    /** Compact order-status join used by statistical courier insights. */
    @org.springframework.data.jpa.repository.Query("""
            SELECT r.courierCompanyId AS courierCompanyId, o.orderStatus AS orderStatus
            FROM CourierRecord r, OrderEntity o
            WHERE o.id = r.orderId AND r.courierCompanyId IS NOT NULL
            """)
    List<InsightCourierRow> insightOutcomeRows();

    interface InsightCourierRow {
        Long getCourierCompanyId();
        OrderStatus getOrderStatus();
    }

    /** Removes the courier record for an order — used by the admin hard-delete of an order. */
    void deleteByOrderId(Long orderId);
}
