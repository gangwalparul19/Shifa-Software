package com.shifa.oms.order;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** Persistence boundary for the accounting links of deleted orders (V119). */
public interface OrderDeletionVoucherRepository extends JpaRepository<OrderDeletionVoucher, Long> {

    /** The vouchers a deletion reversed, in the order they were reversed. */
    List<OrderDeletionVoucher> findByDeletionIdOrderByIdAsc(Long deletionId);

    /** The vouchers reversed by a set of deletions (batch load for the delete / restore history). */
    List<OrderDeletionVoucher> findByDeletionIdInOrderByIdAsc(Collection<Long> deletionIds);

    /**
     * The newest link of this order and source that has been re-posted by a restore, so a second
     * delete can find the voucher that is live now (the replacement) instead of the old, already
     * reversed original.
     */
    Optional<OrderDeletionVoucher>
            findFirstByOrderIdAndLedgerSourceTypeAndReplacementVoucherIdIsNotNullOrderByIdDesc(
                    Long orderId, String ledgerSourceType);
}
