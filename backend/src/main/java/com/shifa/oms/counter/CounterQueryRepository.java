package com.shifa.oms.counter;

import com.shifa.oms.counter.dto.CounterCollectionRow;
import com.shifa.oms.order.OrderEntity;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Read-only query for the receptionist's day-end tally. JPQL on {@link OrderEntity}, so the
 * soft-delete restriction on the entity applies and a deleted order's payments never count.
 */
public interface CounterQueryRepository extends Repository<OrderEntity, Long> {

    /**
     * Balances collected at the counter in {@code [from, to)}, newest first. When
     * {@code anyCollector} is true every collector is included and {@code collectorId} must still
     * be non-null (callers pass {@code -1L}).
     */
    @Query("""
            select new com.shifa.oms.counter.dto.CounterCollectionRow(
                    o.id, o.orderCode, o.customerName, p.id, p.amountReceived, p.paymentMethod,
                    p.bankAccountNameSnapshot, p.collectedByName, p.capturedAt)
            from OrderEntity o join o.payments p
            where p.collectedById is not null
              and p.capturedAt >= :from and p.capturedAt < :to
              and (:anyCollector = true or p.collectedById = :collectorId)
            order by p.capturedAt desc, p.id desc
            """)
    List<CounterCollectionRow> collectionsBetween(@Param("from") LocalDateTime from,
                                                  @Param("to") LocalDateTime to,
                                                  @Param("anyCollector") boolean anyCollector,
                                                  @Param("collectorId") Long collectorId);
}
