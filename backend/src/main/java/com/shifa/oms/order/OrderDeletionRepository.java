package com.shifa.oms.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Persistence boundary for {@link OrderDeletion} audit records (V119). */
public interface OrderDeletionRepository extends JpaRepository<OrderDeletion, Long> {

    /** Every deletion of one order, newest first (the order's delete / restore history). */
    List<OrderDeletion> findByOrderIdOrderByIdDesc(Long orderId);

    /** The deletion that is currently in force for an order (not yet restored), if any. */
    Optional<OrderDeletion> findFirstByOrderIdAndRestoredAtIsNullOrderByIdDesc(Long orderId);

    /** Deletions still in force for a set of orders (batch load for the Deleted orders list). */
    List<OrderDeletion> findByOrderIdInAndRestoredAtIsNullOrderByIdDesc(Collection<Long> orderIds);
}
