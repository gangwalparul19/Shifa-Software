package com.shifa.oms.reporting.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The TOTAL row of a report, computed from the report's own rows.
 *
 * <p>Because the total is the sum of the very cells that are displayed and
 * exported, the screen, the Excel file and the PDF can never disagree with each
 * other. Only columns that can honestly be added up are summed; averages,
 * percentages, ranks and per-group distinct counts are left blank rather than
 * given a figure that would be wrong.
 */
public final class ReportTotals {

    /** Text shown in the first cell of the total row. */
    public static final String LABEL = "TOTAL";

    private static final Map<ReportType, Set<String>> SUMMED = new EnumMap<>(ReportType.class);

    static {
        SUMMED.put(ReportType.DAILY, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.WEEKLY, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.MONTHLY, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.PRODUCT, Set.of("Quantity", "Total Sales"));
        SUMMED.put(ReportType.STATE, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.CUSTOMER, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.SALESPERSON, Set.of("Total Amount", "Amount Received", "On-Delivery Amount"));
        SUMMED.put(ReportType.SALESPERSON_SUMMARY,
                Set.of("Orders", "Total Sales", "Amount Received", "Delivered", "Pending COD"));
        SUMMED.put(ReportType.SALESPERSON_PRODUCT, Set.of("Quantity", "Total Sales"));
        // Orders / Customers are distinct counts per executive-product row, so they are not additive.
        SUMMED.put(ReportType.EXECUTIVE_PRODUCT_DETAIL, Set.of("Quantity", "Total Sales"));
        SUMMED.put(ReportType.ORDERS_BY_LEAD_SOURCE, Set.of("Orders"));
        SUMMED.put(ReportType.ORDERS_BY_STATUS, Set.of("Orders"));
        SUMMED.put(ReportType.ORDERS_BY_SALESPERSON, Set.of("Orders", "Total Sales"));
        SUMMED.put(ReportType.ORDERS_BY_PAYMENT_METHOD, Set.of("Orders", "Total Sales", "Amount Received"));
        SUMMED.put(ReportType.PAYMENTS,
                Set.of("Orders", "Total Sales", "Amount Received", "On-Delivery Amount", "Outstanding"));
        SUMMED.put(ReportType.OUTSTANDING, Set.of("Total", "Received", "Balance Due"));
        SUMMED.put(ReportType.COD_REMITTANCE, Set.of("On-Delivery Amount"));
        SUMMED.put(ReportType.EXPENSES, Set.of("Amount"));
        SUMMED.put(ReportType.PURCHASE_ORDERS, Set.of("Total"));
        SUMMED.put(ReportType.RETURNS, Set.of("Refund"));
        SUMMED.put(ReportType.STOCK, Set.of("Change"));
        // Deliberately absent (no total row): EXECUTIVE_PRODUCT_MATRIX already ends with its own
        // TOTAL row; TOP_EXECUTIVES_* list only the top few per group (a total would mislead);
        // DELIVERY_OUTCOME carries its own "Total orders in period" row.
    }

    private ReportTotals() {
    }

    /**
     * The total row for the table, aligned to its headers, or {@code null} when the
     * report type has no meaningful total or there are no rows.
     */
    public static List<String> of(ReportType type, TabularData table) {
        Set<String> summed = SUMMED.get(type);
        if (summed == null || table == null || table.rows().isEmpty()) {
            return null;
        }
        List<String> headers = table.headers();
        List<String> totals = new ArrayList<>(headers.size());
        for (int c = 0; c < headers.size(); c++) {
            if (c == 0) {
                totals.add(LABEL);
            } else if (summed.contains(headers.get(c))) {
                totals.add(sumColumn(table.rows(), c));
            } else {
                totals.add("");
            }
        }
        return totals;
    }

    /**
     * Adds up one column. Blank cells are skipped; if any cell is not a number the
     * column is left blank, because a partial sum would silently be wrong.
     */
    private static String sumColumn(List<List<String>> rows, int column) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (List<String> row : rows) {
            String cell = column < row.size() ? row.get(column) : null;
            if (cell == null || cell.isBlank()) {
                continue;
            }
            try {
                sum = sum.add(new BigDecimal(cell.trim()));
                any = true;
            } catch (NumberFormatException e) {
                return "";
            }
        }
        return any ? sum.toPlainString() : "";
    }
}
