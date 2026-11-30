package com.shifa.oms.dashboard.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The in-house ("Ishika Enterprise") delivery tracker on the admin dashboard: where each in-house
 * order is right now and how much COD is riding on it, for the orders <em>placed</em> in the chosen
 * period (today by default; "Overall" gives every order, whenever it was placed). Each order is shown
 * at its current stage, so the figures match the Orders list the cards link to.
 *
 * @param asOf                    the business day (IST) the ages are measured against
 * @param codToCollect            COD still to collect from customers on in-house orders that
 *                                have not been delivered yet (the first four stages)
 * @param ordersOnTheWay          in-house orders in the first four stages
 * @param codCollectedUnsettled   COD the delivery team has already collected but the accountant
 *                                has not settled (unsettled COD receivables of in-house orders)
 * @param collectedUnsettledCount number of such receivables
 * @param oldestUnsettledDays     age in days of the oldest of them, or null when there are none
 * @param unsettledOverSla        how many of them are older than the SLA
 * @param unsettledOverSlaAmount  their total
 * @param slaDays                 the SLA in days ({@code app.reconciliation.cod-sla-days})
 * @param needsActionOrders       in-house orders whose delivery failed or was refused
 * @param stages                  the stage-by-stage tracker, in delivery order
 * @param period                  the period name applied (TODAY, YESTERDAY, ..., OVERALL, CUSTOM)
 * @param periodLabel             what the period is called on screen
 * @param from                    first day included (IST), or null when there is no start limit
 * @param to                      last day included (IST), or null when there is no end limit
 * @param stuckShipments          QuikShip orders whose shipment failed in this period and still wait to
 *                                be moved to in-house delivery
 * @param stuckShipmentsOpen      every such order, whenever it failed, so an older one cannot hide
 *                                behind a short period
 */
public record InHouseSummaryResponse(
        LocalDate asOf,
        BigDecimal codToCollect,
        long ordersOnTheWay,
        BigDecimal codCollectedUnsettled,
        long collectedUnsettledCount,
        Long oldestUnsettledDays,
        long unsettledOverSla,
        BigDecimal unsettledOverSlaAmount,
        int slaDays,
        long needsActionOrders,
        List<Stage> stages,
        String period,
        String periodLabel,
        LocalDate from,
        LocalDate to,
        long stuckShipments,
        long stuckShipmentsOpen) {

    /**
     * One delivery stage.
     *
     * @param key         stable identifier (PREPARING, HANDED_OVER, ON_THE_WAY, OUT_FOR_DELIVERY, NEEDS_ACTION)
     * @param label       what staff call it
     * @param hint        one line on what the stage means / what to do
     * @param statuses    the exact order statuses it covers (what the drill-down link filters on)
     * @param orderCount  orders in the stage
     * @param codAmount   COD on those orders: still to collect for the live stages, the COD that
     *                    was not collected for NEEDS_ACTION
     * @param oldestDays  age in days of the oldest order's punch date, or null when the stage is empty
     */
    public record Stage(
            String key,
            String label,
            String hint,
            List<String> statuses,
            long orderCount,
            BigDecimal codAmount,
            Long oldestDays) {
    }
}
