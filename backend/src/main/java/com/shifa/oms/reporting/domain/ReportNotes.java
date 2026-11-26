package com.shifa.oms.reporting.domain;

import com.shifa.oms.statemachine.OrderStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Plain-language notes that say how a report is calculated and, above all, what it
 * leaves out. They travel with the report to the screen, the Excel file and the PDF,
 * so a reader comparing a table with the Total Revenue card can see exactly why the
 * figures differ instead of guessing.
 *
 * <p>Pure: no persistence or web concerns. The numbers come from {@link Basis}, a
 * snapshot of the orders in the period.
 */
public final class ReportNotes {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);

    private ReportNotes() {
    }

    /** One kind of order that is left out of every sales figure, with how much it amounts to. */
    public record Excluded(OrderStatus status, long orders, BigDecimal total, BigDecimal received) {
    }

    /**
     * What is in, and what is out, for one report window.
     *
     * @param ordersInPeriod         every order in the period (sales + not-sales)
     * @param saleOrders             orders that count as sales (what the Orders card counts)
     * @param saleTotal              sum of order totals of those orders (the Total Revenue card)
     * @param saleLineTotal          sum of product line values of those orders
     * @param excluded               cancelled / rejected / payment-rejected orders, non-empty entries only
     * @param unattributedSaleOrders sale orders with no salesperson (for example Shopify)
     * @param unattributedSaleTotal  their order totals
     * @param deletedOrders          deleted orders in the period, which no report ever includes
     * @param deletedTotal           their order totals
     * @param ownOrdersOnly          the viewer is a salesperson, so only their own orders are counted
     */
    public record Basis(long ordersInPeriod,
                        long saleOrders,
                        BigDecimal saleTotal,
                        BigDecimal saleLineTotal,
                        List<Excluded> excluded,
                        long unattributedSaleOrders,
                        BigDecimal unattributedSaleTotal,
                        long deletedOrders,
                        BigDecimal deletedTotal,
                        boolean ownOrdersOnly) {

        public long excludedOrders() {
            return excluded.stream().mapToLong(Excluded::orders).sum();
        }

        public BigDecimal excludedTotal() {
            return excluded.stream().map(Excluded::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        public BigDecimal excludedReceived() {
            return excluded.stream().map(Excluded::received).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    /** Builds the {@link Basis} for the orders that fall inside the window. */
    public static Basis basisOf(List<OrderReportRecord> records, DateRange window,
                                long deletedOrders, BigDecimal deletedTotal, boolean ownOrdersOnly) {
        long all = 0;
        long sales = 0;
        BigDecimal saleTotal = BigDecimal.ZERO;
        BigDecimal saleLines = BigDecimal.ZERO;
        long unattributed = 0;
        BigDecimal unattributedTotal = BigDecimal.ZERO;
        Map<OrderStatus, long[]> count = new EnumMap<>(OrderStatus.class);
        Map<OrderStatus, BigDecimal[]> money = new EnumMap<>(OrderStatus.class);

        for (OrderReportRecord o : records) {
            if (o.orderDate() == null || !window.contains(o.orderDate())) {
                continue;
            }
            all++;
            if (ReportAggregator.isNonRevenue(o.orderStatus())) {
                count.computeIfAbsent(o.orderStatus(), k -> new long[1])[0]++;
                BigDecimal[] m = money.computeIfAbsent(o.orderStatus(),
                        k -> new BigDecimal[] {BigDecimal.ZERO, BigDecimal.ZERO});
                m[0] = m[0].add(o.totalAmount());
                m[1] = m[1].add(o.amountReceived());
                continue;
            }
            sales++;
            saleTotal = saleTotal.add(o.totalAmount());
            for (OrderReportRecord.ProductLine line : o.products()) {
                saleLines = saleLines.add(line.lineTotal());
            }
            if (o.salespersonId() == null) {
                unattributed++;
                unattributedTotal = unattributedTotal.add(o.totalAmount());
            }
        }

        List<Excluded> excluded = new ArrayList<>();
        for (OrderStatus s : List.of(OrderStatus.CANCELLED, OrderStatus.REJECTED, OrderStatus.PAYMENT_REJECTED)) {
            long[] c = count.get(s);
            if (c != null && c[0] > 0) {
                BigDecimal[] m = money.get(s);
                excluded.add(new Excluded(s, c[0], m[0], m[1]));
            }
        }
        return new Basis(all, sales, saleTotal, saleLines, List.copyOf(excluded),
                unattributed, unattributedTotal, Math.max(0, deletedOrders),
                deletedTotal == null ? BigDecimal.ZERO : deletedTotal, ownOrdersOnly);
    }

    // --- Order-based reports -------------------------------------------------

    /** Notes for an order-based report (everything except the four module reports). */
    public static List<String> forOrderReport(ReportType type, Basis b, DateRange window) {
        List<String> notes = new ArrayList<>();
        notes.add("Period: " + period(window) + " (by order date, India time).");
        if (b.ownOrdersOnly()) {
            notes.add("You are viewing your own orders only, so every figure covers just the orders you punched.");
        }
        notes.add("Total Revenue (" + inr(b.saleTotal()) + ") is the sum of order totals, GST included and after any "
                + "discount, for the " + b.saleOrders() + " orders that count as sales.");

        switch (type) {
            case DAILY, WEEKLY, MONTHLY ->
                    notes.add("Orders and Total Sales in each row cover sale orders only, so the TOTAL row equals "
                            + "the Total Revenue card.");
            case STATE -> notes.add("Rows cover sale orders only, so the TOTAL row equals the Total Revenue card. "
                    + "Orders with no state recorded are grouped in the blank-state row.");
            case CUSTOMER -> notes.add("Customers are identified by mobile number (by name when there is no number). "
                    + "Rows cover sale orders only, so the TOTAL row equals the Total Revenue card.");
            case PRODUCT -> notes.addAll(lineBasedNotes(b, false));
            case SALESPERSON_PRODUCT, EXECUTIVE_PRODUCT_DETAIL -> notes.addAll(lineBasedNotes(b, true));
            case EXECUTIVE_PRODUCT_MATRIX -> {
                notes.add("Gross Sale adds up product line values before discounts. Net Sale adds up order totals "
                        + "after discounts, so the Net Sale TOTAL equals the Total Revenue card.");
                notes.add(unattributedNote(b));
            }
            case TOP_EXECUTIVES_BY_CATEGORY, TOP_EXECUTIVES_BY_PRODUCT -> {
                String group = type == ReportType.TOP_EXECUTIVES_BY_CATEGORY ? "category" : "product";
                notes.add("Only the top 3 executives are listed for each " + group + ". Every other executive's "
                        + "sales are left out, so these rows do not add up to the Total Revenue card.");
                notes.add("Sales here are product line values (before order discounts). The share % is the share of "
                        + "what executives sold in that " + group + ".");
                notes.add("Repeat customers are counted only inside the selected period, so use a long period when "
                        + "judging retention.");
                if (b.unattributedSaleOrders() > 0) {
                    long n = b.unattributedSaleOrders();
                    notes.add(orders(n) + " (" + inr(b.unattributedSaleTotal()) + ") "
                            + (n == 1 ? "has no salesperson" : "have no salesperson")
                            + " (for example Shopify orders) and " + (n == 1 ? "is" : "are") + " not ranked.");
                }
            }
            case SALESPERSON -> notes.add(detailedListNote(b));
            case SALESPERSON_SUMMARY -> {
                notes.add("Orders, Total Sales, Amount Received and Pending COD cover sale orders only. Delivered "
                        + "counts delivered, COD-collected and closed orders.");
                notes.add("Delivery Success % = Delivered ÷ (Delivered + customer rejected + delivery failed + "
                        + "cancelled), taken over every order in the period. Averages and percentages are not "
                        + "added up in the TOTAL row.");
                notes.add("A salesperson whose orders in the period were all cancelled or rejected is not listed.");
                notes.add(unattributedNote(b));
            }
            case ORDERS_BY_STATUS, ORDERS_BY_LEAD_SOURCE -> notes.add(
                    "Every order in the period is counted here, including cancelled and rejected ones: "
                            + b.ordersInPeriod() + " orders, of which " + b.saleOrders() + " count as sales "
                            + "(the Orders card).");
            case ORDERS_BY_SALESPERSON -> {
                notes.add("Orders counts every order in the period (" + b.ordersInPeriod() + ", including "
                        + b.excludedOrders() + " cancelled or rejected). Total Sales counts sale orders only, "
                        + "so a salesperson with only cancelled orders shows 0.00 sales.");
                notes.add(unattributedNote(b));
            }
            case ORDERS_BY_PAYMENT_METHOD -> {
                String received = b.excludedReceived().signum() > 0
                        ? " " + inr(b.excludedReceived()) + " recorded as received on cancelled or rejected orders "
                                + "is not included."
                        : "";
                notes.add("Rows cover sale orders only. Amount Received is the amount recorded on those orders."
                        + received);
            }
            case DELIVERY_OUTCOME -> {
                notes.add("Orders are counted by their current status, and every order in the period appears in "
                        + "exactly one row, so the rows add up to 'Total orders in period' (" + b.ordersInPeriod()
                        + ", including cancelled and rejected orders).");
                notes.add("Delivered = delivered + COD collected + closed. Delivery Success Rate = Delivered ÷ "
                        + "(Delivered + customer rejected + delivery failed + cancelled). Returned to origin, "
                        + "redispatch, rejected-before-dispatch and in-progress orders are shown but are not part "
                        + "of that rate.");
            }
            case PAYMENTS -> {
                notes.add("Rows cover sale orders only, so Total Sales in the TOTAL row equals the Total Revenue "
                        + "card. Outstanding is what each customer still owes, never below zero.");
                if (b.excludedReceived().signum() > 0) {
                    notes.add(inr(b.excludedReceived()) + " recorded as received on cancelled or rejected orders is "
                            + "not shown in Amount Received.");
                }
            }
            case OUTSTANDING -> notes.add("Lists sale orders where the customer still owes a balance, oldest first. "
                    + "Cancelled and rejected orders are not listed.");
            case COD_REMITTANCE -> notes.add("Lists orders whose on-delivery amount is still pending from the "
                    + "courier, oldest first. This list is not filtered by order status.");
            default -> { }
        }

        boolean listsEveryOrder = type == ReportType.SALESPERSON
                || type == ReportType.ORDERS_BY_STATUS
                || type == ReportType.ORDERS_BY_LEAD_SOURCE
                || type == ReportType.DELIVERY_OUTCOME
                || type == ReportType.COD_REMITTANCE;
        if (!listsEveryOrder) {
            notes.add(excludedNote(b));
        }
        if (b.deletedOrders() > 0) {
            long n = b.deletedOrders();
            notes.add(orders(n) + " (" + inr(b.deletedTotal()) + ") in this period "
                    + (n == 1 ? "was deleted and is" : "were deleted and are") + " never included in any report.");
        }
        notes.removeIf(String::isBlank);
        return List.copyOf(notes);
    }

    /** Notes for the per-module reports (expenses, purchase orders, returns, stock). */
    public static List<String> forModuleReport(ReportType type, DateRange window) {
        List<String> notes = new ArrayList<>();
        switch (type) {
            case EXPENSES -> {
                notes.add("Period: " + period(window) + " (by expense date).");
                notes.add("Every expense dated in the period is listed, in all categories. The TOTAL row adds up "
                        + "the Amount column.");
            }
            case PURCHASE_ORDERS -> {
                notes.add("Period: " + period(window) + " (by the date the purchase order was created).");
                notes.add("Every purchase order created in the period is listed, whatever its status. The TOTAL row "
                        + "adds up all of them.");
            }
            case RETURNS -> {
                notes.add("Period: " + period(window) + " (by the date the return was created).");
                notes.add("Every return created in the period is listed, whatever its status. The TOTAL row adds up "
                        + "the Refund column; a return with no refund amount yet counts as nothing.");
            }
            case STOCK -> {
                notes.add("Period: " + period(window) + " (by movement date).");
                notes.add("Every stock movement in the period is listed. The TOTAL row is the net change: stock "
                        + "added minus stock removed.");
            }
            default -> { }
        }
        return List.copyOf(notes);
    }

    // --- Pieces --------------------------------------------------------------

    /** Tie-out for reports that add up product lines instead of order totals. */
    private static List<String> lineBasedNotes(Basis b, boolean mentionUnattributed) {
        List<String> notes = new ArrayList<>();
        BigDecimal lines = b.saleLineTotal();
        BigDecimal orders = b.saleTotal();
        notes.add("This report adds up product line values (price × quantity, GST included): " + inr(lines)
                + " across the sale orders. The Total Revenue card (" + inr(orders)
                + ") adds up order totals instead.");
        BigDecimal diff = lines.subtract(orders);
        if (diff.signum() == 0) {
            notes.add("The two match exactly for this period.");
        } else if (diff.signum() > 0) {
            notes.add("The difference of " + inr(diff) + " is order-level discounts and rounding (net of any "
                    + "shipping charges). They belong to the whole order, not to any one product, so they cannot be "
                    + "shown against a product.");
        } else {
            notes.add("Order totals are " + inr(diff.negate()) + " higher than the product lines: shipping or "
                    + "handling charges and rounding added to the order, which do not belong to any product.");
        }
        if (mentionUnattributed) {
            notes.add(unattributedNote(b));
        }
        return notes;
    }

    private static String detailedListNote(Basis b) {
        if (b.excludedOrders() == 0) {
            return "No cancelled or rejected orders in this period, so the TOTAL row equals the Total Revenue card.";
        }
        return "This list shows every order in the period, including " + orders(b.excludedOrders()) + " that were "
                + "cancelled or rejected (see the Order Status column). The TOTAL row therefore includes "
                + inr(b.excludedTotal()) + " that is not part of the Total Revenue card (" + inr(b.saleTotal())
                + ").";
    }

    private static String excludedNote(Basis b) {
        if (b.excluded().isEmpty()) {
            return "No cancelled or rejected orders in this period.";
        }
        List<String> parts = new ArrayList<>();
        for (Excluded e : b.excluded()) {
            parts.add(e.orders() + " " + statusWord(e.status(), e.orders()) + " (" + inr(e.total()) + ")");
        }
        return "Not counted as sales: " + String.join(", ", parts) + ".";
    }

    private static String unattributedNote(Basis b) {
        if (b.unattributedSaleOrders() == 0) {
            return "";
        }
        long n = b.unattributedSaleOrders();
        return orders(n) + " (" + inr(b.unattributedSaleTotal()) + ") " + (n == 1 ? "has" : "have")
                + " no salesperson (for example Shopify orders) and " + (n == 1 ? "appears" : "appear")
                + " as UNSPECIFIED.";
    }

    private static String statusWord(OrderStatus status, long count) {
        String noun = count == 1 ? "order" : "orders";
        return switch (status) {
            case CANCELLED -> "cancelled " + noun;
            case REJECTED -> "rejected " + noun;
            case PAYMENT_REJECTED -> "payment-rejected " + noun;
            default -> noun;
        };
    }

    private static String orders(long n) {
        return n + (n == 1 ? " order" : " orders");
    }

    private static String period(DateRange window) {
        LocalDate from = window.from();
        LocalDate to = window.to();
        if (from == null && to == null) {
            return "all time";
        }
        if (from != null && to != null) {
            return from.equals(to) ? DAY.format(from) : DAY.format(from) + " to " + DAY.format(to);
        }
        return from != null ? "from " + DAY.format(from) : "up to " + DAY.format(to);
    }

    /** Rupees with Indian digit grouping, e.g. {@code ₹1,04,74,318.73}. */
    static String inr(BigDecimal value) {
        BigDecimal v = (value == null ? BigDecimal.ZERO : value).setScale(2, RoundingMode.HALF_UP);
        String plain = v.abs().toPlainString();
        int dot = plain.indexOf('.');
        String whole = plain.substring(0, dot);
        String fraction = plain.substring(dot);
        String grouped;
        if (whole.length() <= 3) {
            grouped = whole;
        } else {
            String lastThree = whole.substring(whole.length() - 3);
            String rest = whole.substring(0, whole.length() - 3);
            StringBuilder sb = new StringBuilder();
            int i = rest.length();
            while (i > 2) {
                sb.insert(0, "," + rest.substring(i - 2, i));
                i -= 2;
            }
            sb.insert(0, rest.substring(0, i));
            grouped = sb + "," + lastThree;
        }
        return (v.signum() < 0 ? "-" : "") + "₹" + grouped + fraction;
    }
}
