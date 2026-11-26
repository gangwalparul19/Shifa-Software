package com.shifa.oms.order;

import com.shifa.oms.common.ValidationException;
import com.shifa.oms.ledger.Voucher;
import com.shifa.oms.ledger.VoucherRepository;
import com.shifa.oms.ledger.VoucherService;
import com.shifa.oms.ledger.autopost.SourcePostingLog;
import com.shifa.oms.ledger.autopost.SourcePostingLogRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The accounting half of deleting and restoring a POS order (V119).
 *
 * <p>Posted vouchers are immutable. Deleting an order therefore posts an exact reversal of each
 * voucher the order produced, on that voucher's own date, so the General Ledger agrees with the
 * GST and P&amp;L reports (which are built from the orders and stop counting a deleted one).
 * Restoring posts the original lines again. Each step is recorded in
 * {@link OrderDeletionVoucher}, whose id is the retry-safe source key of the voucher it created
 * (the same pattern as the punched-date correction).
 *
 * <p>Three sources can hold an order's vouchers, all keyed by the order id: {@code ORDER} (the
 * sales voucher), {@code PAYMENT} (an upfront receipt, older orders) and {@code ORDER_DELIVERY}
 * (cash collected at delivery, older part-paid POS orders). Returns and payment corrections are
 * refused by {@link OrderDeletionGuard} instead.
 */
@Component
public class OrderDeletionLedger {

    /** {@code vouchers.source_type} is VARCHAR(20), so these stay at 20 characters or fewer. */
    static final String SOURCE_REVERSAL = "ORDER_DEL_REVERSAL";
    static final String SOURCE_REPOST = "ORDER_DEL_REPOST";

    /** The ledger sources whose vouchers are reversed with the order, in posting order. */
    static final List<String> LEDGER_SOURCES = List.of("ORDER", "PAYMENT", "ORDER_DELIVERY");

    private final VoucherRepository voucherRepository;
    private final SourcePostingLogRepository sourcePostingLogRepository;
    private final VoucherService voucherService;
    private final OrderDeletionVoucherRepository linkRepository;

    public OrderDeletionLedger(VoucherRepository voucherRepository,
                               SourcePostingLogRepository sourcePostingLogRepository,
                               VoucherService voucherService,
                               OrderDeletionVoucherRepository linkRepository) {
        this.voucherRepository = voucherRepository;
        this.sourcePostingLogRepository = sourcePostingLogRepository;
        this.voucherService = voucherService;
        this.linkRepository = linkRepository;
    }

    /**
     * The vouchers of this order that are in force right now (not reversed), one per ledger
     * source that has posted. An order with no posted accounting (a held POS order) returns an
     * empty list.
     *
     * @throws ValidationException when a voucher was reversed outside this workflow, because it
     *                             cannot safely be reversed or restored automatically
     */
    @Transactional(readOnly = true)
    public List<Voucher> liveVouchers(Long orderId) {
        List<Voucher> live = new ArrayList<>();
        for (String sourceType : LEDGER_SOURCES) {
            liveVoucher(sourceType, orderId).ifPresent(live::add);
        }
        return live;
    }

    /**
     * Reverses every live voucher of the order and links each reversal to the deletion.
     *
     * @return the links created (empty when the order had no posted accounting)
     */
    @Transactional
    public List<OrderDeletionVoucher> reverseAll(OrderDeletion deletion, Long orderId, String reason) {
        List<OrderDeletionVoucher> links = new ArrayList<>();
        for (String sourceType : LEDGER_SOURCES) {
            Optional<Voucher> live = liveVoucher(sourceType, orderId);
            if (live.isEmpty()) {
                continue;
            }
            Voucher voucher = live.get();
            OrderDeletionVoucher link = linkRepository.saveAndFlush(new OrderDeletionVoucher(
                    deletion.getId(), orderId, sourceType, voucher.getVoucherDate(), voucher.getId()));
            Voucher reversal = voucherService.reverseForOrderDeletion(
                    voucher.getId(), SOURCE_REVERSAL, link.getId(), reason);
            link.markReversed(reversal.getId());
            links.add(linkRepository.save(link));
        }
        return links;
    }

    /**
     * Posts the original lines again for every voucher the deletion reversed.
     *
     * @return the links after the restore
     */
    @Transactional
    public List<OrderDeletionVoucher> repostAll(OrderDeletion deletion, String reason) {
        List<OrderDeletionVoucher> links = new ArrayList<>();
        for (OrderDeletionVoucher link : linkRepository.findByDeletionIdOrderByIdAsc(deletion.getId())) {
            if (link.getReplacementVoucherId() == null) {
                Voucher posted = voucherService.repostForOrderRestore(
                        link.getOriginalVoucherId(), SOURCE_REPOST, link.getId(), reason);
                link.markRestored(posted.getId());
                linkRepository.save(link);
            }
            links.add(link);
        }
        return links;
    }

    /**
     * The voucher in force for one source. After a restore the original is reversed and a
     * replacement is live, so a second delete follows the link to the replacement.
     */
    private Optional<Voucher> liveVoucher(String sourceType, Long orderId) {
        Optional<Voucher> found = findSourceVoucher(sourceType, orderId);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        Voucher original = found.get();
        if (original.getReversedByVoucherId() == null) {
            return Optional.of(original);
        }
        Optional<OrderDeletionVoucher> restored = linkRepository
                .findFirstByOrderIdAndLedgerSourceTypeAndReplacementVoucherIdIsNotNullOrderByIdDesc(
                        orderId, sourceType);
        if (restored.isEmpty()) {
            throw new ValidationException("The " + label(sourceType) + " accounting entry of this order was "
                    + "already reversed outside the order workflow, so it cannot be reversed again "
                    + "automatically. Ask the accountant to review the entry first.");
        }
        Voucher replacement = voucherRepository.findById(restored.get().getReplacementVoucherId())
                .orElseThrow(() -> new ValidationException(
                        "The restored " + label(sourceType) + " accounting entry of this order is missing."));
        if (replacement.getReversedByVoucherId() != null) {
            throw new ValidationException("The restored " + label(sourceType) + " accounting entry of this "
                    + "order was reversed outside the order workflow. Ask the accountant to review it first.");
        }
        return Optional.of(replacement);
    }

    private Optional<Voucher> findSourceVoucher(String sourceType, Long sourceId) {
        Optional<Voucher> direct = voucherRepository.findBySourceTypeAndSourceId(sourceType, sourceId);
        if (direct.isPresent()) {
            return direct;
        }
        return sourcePostingLogRepository.findBySourceTypeAndSourceId(sourceType, sourceId)
                .map(SourcePostingLog::getVoucherId)
                .flatMap(voucherRepository::findById);
    }

    private static String label(String sourceType) {
        return switch (sourceType) {
            case "ORDER" -> "sales";
            case "PAYMENT" -> "payment receipt";
            default -> "delivery receipt";
        };
    }
}
