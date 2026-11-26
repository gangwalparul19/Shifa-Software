package com.shifa.oms.reporting.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * A generated report as returned to the Admin UI (Req 20.1, 20.2, 20.3). Carries
 * the report type, the applied window bounds, the displayed table (headers +
 * rows, exactly what the export files reproduce), and the headline metrics.
 *
 * <p>{@code totals} is the TOTAL row, aligned to {@code headers}, computed from
 * {@code rows} themselves (so it covers every row, not just the page on screen);
 * it is {@code null} when the report has no meaningful total. {@code notes} says
 * how the report is calculated and what it leaves out. Both are shown on screen
 * and written into the Excel and PDF exports.
 */
public record ReportResponse(
        String type,
        LocalDate from,
        LocalDate to,
        List<String> headers,
        List<List<String>> rows,
        ReportSummary summary,
        List<String> totals,
        List<String> notes) {

    public ReportResponse {
        notes = notes == null ? List.of() : List.copyOf(notes);
    }

    /** A report with no total row and no notes. */
    public ReportResponse(String type, LocalDate from, LocalDate to, List<String> headers,
                          List<List<String>> rows, ReportSummary summary) {
        this(type, from, to, headers, rows, summary, null, List.of());
    }
}
