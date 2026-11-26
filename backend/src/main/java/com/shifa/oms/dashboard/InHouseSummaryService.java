package com.shifa.oms.dashboard;

import com.shifa.oms.dashboard.dto.InHouseSummaryResponse;
import com.shifa.oms.dashboard.dto.InHouseSummaryResponse.Stage;
import com.shifa.oms.statemachine.OrderStatus;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds the live in-house ("Ishika Enterprise") delivery tracker for the admin
 * dashboard. In-house orders are delivered and paid for by Shifa's own team, so no
 * courier webhook reports on them and no courier remits the COD; before this the
 * only place they showed was a period-based widget at the bottom of the dashboard.
 *
 * <p>Read-only and not period-based: every figure is the open work as of now. Orders
 * are grouped into five delivery stages from one SQL GROUP BY, and the cash the team
 * has already collected but the accountant has not settled comes from the unsettled
 * COD receivables of in-house orders. Both use the shared in-house rule
 * ({@link InHouseQueryRepository}), the same one the Orders-list filter uses.
 */
@Service
public class InHouseSummaryService {

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");

    /** One delivery stage and the exact statuses it covers. */
    private enum StageDef {
        PREPARING("Being prepared", "Approved and being packed. Nothing has left the warehouse yet.",
                OrderStatus.APPROVED, OrderStatus.LABEL_GENERATED, OrderStatus.PACKED),
        HANDED_OVER("Handed to delivery", "Packed and handed over. Waiting for someone to dispatch it.",
                OrderStatus.HANDED_TO_DELIVERY),
        ON_THE_WAY("Dispatched / in transit", "On its way to the customer.",
                OrderStatus.DISPATCHED, OrderStatus.IN_TRANSIT),
        OUT_FOR_DELIVERY("Out for delivery", "With the delivery person today.",
                OrderStatus.OUT_FOR_DELIVERY),
        NEEDS_ACTION("Failed / refused", "Not delivered. Retry the delivery or send it back (RTO).",
                OrderStatus.CUSTOMER_REJECTED, OrderStatus.DELIVERY_FAILED);

        private final String label;
        private final String hint;
        private final Set<OrderStatus> statuses;

        StageDef(String label, String hint, OrderStatus first, OrderStatus... more) {
            this.label = label;
            this.hint = hint;
            this.statuses = EnumSet.of(first, more);
        }

        /** The stages whose COD is still to be collected from the customer (everything but the failures). */
        boolean isLive() {
            return this != NEEDS_ACTION;
        }
    }

    private static final Set<OrderStatus> TRACKED_STATUSES = trackedStatuses();

    private static Set<OrderStatus> trackedStatuses() {
        Set<OrderStatus> all = EnumSet.noneOf(OrderStatus.class);
        for (StageDef def : StageDef.values()) {
            all.addAll(def.statuses);
        }
        return all;
    }

    private final InHouseQueryRepository repository;
    private final int slaDays;
    private final Clock clock;

    @Autowired
    public InHouseSummaryService(InHouseQueryRepository repository,
                                 @Value("${app.reconciliation.cod-sla-days:14}") int slaDays) {
        this(repository, slaDays, Clock.system(BUSINESS_ZONE));
    }

    /** Package-visible constructor allowing a fixed clock in tests. */
    InHouseSummaryService(InHouseQueryRepository repository, int slaDays, Clock clock) {
        this.repository = repository;
        this.slaDays = slaDays;
        this.clock = clock;
    }

    /** Builds the tracker from the current data. */
    @Transactional(readOnly = true)
    public InHouseSummaryResponse summary() {
        LocalDate today = LocalDate.now(clock);

        Map<OrderStatus, InHouseQueryRepository.StageRow> byStatus = new EnumMap<>(OrderStatus.class);
        for (InHouseQueryRepository.StageRow row : repository.stageTotals(TRACKED_STATUSES)) {
            if (row.getOrderStatus() != null) {
                byStatus.put(row.getOrderStatus(), row);
            }
        }

        List<Stage> stages = new ArrayList<>();
        BigDecimal codToCollect = BigDecimal.ZERO;
        long onTheWay = 0;
        long needsAction = 0;
        for (StageDef def : StageDef.values()) {
            long count = 0;
            BigDecimal cod = BigDecimal.ZERO;
            LocalDateTime oldest = null;
            for (OrderStatus status : def.statuses) {
                InHouseQueryRepository.StageRow row = byStatus.get(status);
                if (row == null) {
                    continue;
                }
                count += nz(row.getOrderCount());
                // Live stages: what is still to collect. Failed: what was NOT collected
                // (the outstanding is cleared on failure, so the order's COD value is the figure).
                cod = cod.add(def.isLive() ? nz(row.getOutstandingAmount()) : nz(row.getCodAmount()));
                if (row.getOldestCreatedAt() != null
                        && (oldest == null || row.getOldestCreatedAt().isBefore(oldest))) {
                    oldest = row.getOldestCreatedAt();
                }
            }
            if (def.isLive()) {
                codToCollect = codToCollect.add(cod);
                onTheWay += count;
            } else {
                needsAction += count;
            }
            stages.add(new Stage(def.name(), def.label, def.hint,
                    def.statuses.stream().map(Enum::name).toList(),
                    count, scale(cod), ageInDays(oldest, today)));
        }

        InHouseQueryRepository.UnsettledRow unsettled = repository.unsettledCod();
        // Same SLA rule as CodAgingService: past it once the age in whole days exceeds slaDays.
        LocalDateTime cutoff = today.minusDays(slaDays).atStartOfDay();
        InHouseQueryRepository.UnsettledRow overSla = repository.unsettledCodCreatedBefore(cutoff);

        return new InHouseSummaryResponse(
                today,
                scale(codToCollect),
                onTheWay,
                scale(unsettled == null ? null : unsettled.getAmount()),
                unsettled == null ? 0 : nz(unsettled.getReceivableCount()),
                unsettled == null ? null : ageInDays(unsettled.getOldestCreatedAt(), today),
                overSla == null ? 0 : nz(overSla.getReceivableCount()),
                scale(overSla == null ? null : overSla.getAmount()),
                slaDays,
                needsAction,
                stages);
    }

    private static Long ageInDays(LocalDateTime since, LocalDate today) {
        if (since == null) {
            return null;
        }
        return Math.max(0L, ChronoUnit.DAYS.between(since.toLocalDate(), today));
    }

    private static long nz(Long v) {
        return v == null ? 0L : v;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static BigDecimal scale(BigDecimal v) {
        return nz(v).setScale(2, java.math.RoundingMode.HALF_UP);
    }
}
