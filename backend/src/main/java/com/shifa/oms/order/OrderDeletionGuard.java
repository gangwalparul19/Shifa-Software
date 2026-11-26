package com.shifa.oms.order;

import com.shifa.oms.common.ValidationException;
import com.shifa.oms.courier.CourierRecordRepository;
import com.shifa.oms.gst.filing.ReturnFilingRepository;
import com.shifa.oms.gst.filing.domain.FilingStatus;
import com.shifa.oms.gst.filing.domain.ReturnType;
import com.shifa.oms.ledger.Voucher;
import com.shifa.oms.platform.outbox.OutboxEvent;
import com.shifa.oms.platform.outbox.OutboxEventRepository;
import com.shifa.oms.quikshipx.OrderShipmentRepository;
import com.shifa.oms.reconciliation.ReceivableEntity;
import com.shifa.oms.reconciliation.ReceivableRepository;
import com.shifa.oms.reconciliation.SettlementAllocation;
import com.shifa.oms.reconciliation.SettlementAllocationRepository;
import com.shifa.oms.reconciliation.SettlementTargetType;
import com.shifa.oms.reconciliation.domain.ReceivableType;
import com.shifa.oms.returns.OrderReturnRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

/**
 * Every reason an ADMIN may not delete (or restore) a POS order, in one place.
 *
 * <p>Deleting an order after approval reaches into figures other people rely on: filed GST
 * returns, bank reconciliation, courier and credit-note records. Rather than quietly changing
 * those, each rule below refuses with a message that says what to do instead. The rules are
 * deliberately conservative: a refused delete can be retried once the blocker is cleared, while a
 * silently altered filed return cannot be undone.
 */
@Component
public class OrderDeletionGuard {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final ReturnFilingRepository returnFilingRepository;
    private final SettlementAllocationRepository settlementAllocationRepository;
    private final ReceivableRepository receivableRepository;
    private final OrderReturnRepository orderReturnRepository;
    private final OrderShipmentRepository orderShipmentRepository;
    private final CourierRecordRepository courierRecordRepository;
    private final PaymentCorrectionRepository paymentCorrectionRepository;
    private final OutboxEventRepository outboxEventRepository;

    public OrderDeletionGuard(ReturnFilingRepository returnFilingRepository,
                              SettlementAllocationRepository settlementAllocationRepository,
                              ReceivableRepository receivableRepository,
                              OrderReturnRepository orderReturnRepository,
                              OrderShipmentRepository orderShipmentRepository,
                              CourierRecordRepository courierRecordRepository,
                              PaymentCorrectionRepository paymentCorrectionRepository,
                              OutboxEventRepository outboxEventRepository) {
        this.returnFilingRepository = returnFilingRepository;
        this.settlementAllocationRepository = settlementAllocationRepository;
        this.receivableRepository = receivableRepository;
        this.orderReturnRepository = orderReturnRepository;
        this.orderShipmentRepository = orderShipmentRepository;
        this.courierRecordRepository = courierRecordRepository;
        this.paymentCorrectionRepository = paymentCorrectionRepository;
        this.outboxEventRepository = outboxEventRepository;
    }

    /**
     * Refuses the delete of a POS order when it would change something already final.
     *
     * @param order        the (locked) order about to be deleted
     * @param liveVouchers the order's vouchers that the delete is going to reverse
     */
    @Transactional(readOnly = true)
    public void requireDeletable(OrderEntity order, List<Voucher> liveVouchers) {
        String code = order.getOrderCode();
        Long id = order.getId();

        List<LocalDate> dates = new ArrayList<>();
        if (order.getCreatedAt() != null) {
            dates.add(order.getCreatedAt().toLocalDate());
        }
        for (Voucher voucher : liveVouchers) {
            dates.add(voucher.getVoucherDate());
        }
        requireOpenReturnPeriods(code, dates, false);

        if (!orderReturnRepository.findByOrderIdOrderByCreatedAtDesc(id).isEmpty()) {
            throw refusal(code, "has a return or credit note recorded against it. A return is the correct "
                    + "way to undo a sale that already happened; deleting would leave that credit note "
                    + "without its sale.");
        }
        if (orderShipmentRepository.existsByOrderId(id)
                || courierRecordRepository.findByOrderId(id).isPresent()) {
            throw refusal(code, "has a courier shipment attached. A counter sale should have none, so check "
                    + "the order before deleting it.");
        }
        if (paymentCorrectionRepository.existsByOrderId(id)) {
            throw refusal(code, "has an administrator payment correction on record, so its accounting needs "
                    + "a manual review by the accountant first.");
        }

        for (OrderPayment payment : order.getPayments()) {
            if (payment.getId() != null && isAllocated(SettlementAllocation.canonicalKey(
                    SettlementTargetType.ORDER_PAYMENT, null, payment.getId(), null))) {
                throw refusal(code, "has a payment that was matched to a bank statement in the Settlement "
                        + "Center. Undo that reconciliation first, then delete the order.");
            }
        }
        for (ReceivableEntity receivable : receivableRepository.findByOrderIdAndType(id, ReceivableType.COD_RECEIVABLE)) {
            if (!receivable.isSettled()) {
                throw refusal(code, "still has an unsettled cash-on-delivery balance in Reconciliation. "
                        + "Settle or clear that balance first.");
            }
            if (isAllocated(SettlementAllocation.canonicalKey(
                    SettlementTargetType.COD_RECEIVABLE, null, null, receivable.getId()))) {
                throw refusal(code, "has a cash-on-delivery amount that was matched in the Settlement "
                        + "Center. Undo that reconciliation first, then delete the order.");
            }
        }
        if (!receivableRepository.findByOrderIdAndType(id, ReceivableType.CLAIM_RECEIVABLE).isEmpty()) {
            throw refusal(code, "has a courier claim recorded against it.");
        }

        for (OutboxEvent event : outboxEventRepository.findByAggregateTypeAndAggregateIdAndEventType(
                OutboxEvent.AGGREGATE_LEDGER_SOURCE, id, OutboxEvent.EVENT_LEDGER_POST)) {
            String status = event.getStatus();
            if (!OutboxEvent.STATUS_SENT.equals(status) && !OutboxEvent.STATUS_SKIPPED.equals(status)) {
                throw refusal(code, "still has accounting entries being posted. Wait a minute and try "
                        + "again, or ask the accountant to resolve the failed posting.");
            }
        }
    }

    /**
     * Refuses a change to a month whose GSTR-1 or GSTR-3B is already filed. Deleting or restoring
     * an order moves it in or out of that month's figures, which would silently disagree with the
     * return that was filed.
     *
     * @param restoring {@code true} for a restore, {@code false} for a delete (wording only)
     */
    @Transactional(readOnly = true)
    public void requireOpenReturnPeriods(String orderCode, Collection<LocalDate> dates, boolean restoring) {
        Set<YearMonth> months = new TreeSet<>();
        for (LocalDate date : dates) {
            if (date != null) {
                months.add(YearMonth.from(date));
            }
        }
        for (YearMonth month : months) {
            for (ReturnType type : ReturnType.values()) {
                boolean filed = returnFilingRepository
                        .findByPeriodYearAndPeriodMonthAndReturnType(month.getYear(), month.getMonthValue(), type)
                        .map(filing -> filing.getStatus() == FilingStatus.FILED)
                        .orElse(false);
                if (filed) {
                    throw new ValidationException("Order " + orderCode + " cannot be "
                            + (restoring ? "restored" : "deleted") + ": "
                            + type.name().replace("GSTR", "GSTR-") + " for " + MONTH.format(month)
                            + " is already filed, and " + (restoring ? "restoring" : "deleting")
                            + " the order would change the filed figures. Raise a return or credit note "
                            + "instead, or ask the CA to reopen the period.");
                }
            }
        }
    }

    private boolean isAllocated(String targetKey) {
        BigDecimal allocated = settlementAllocationRepository.sumByTargetKey(targetKey);
        return allocated != null && allocated.signum() > 0;
    }

    private static ValidationException refusal(String orderCode, String why) {
        return new ValidationException("Order " + orderCode + " cannot be deleted: it " + why);
    }
}
