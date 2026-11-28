package com.shifa.oms.reporting;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import com.shifa.oms.common.ApiException;
import com.shifa.oms.reporting.domain.ReportType;
import com.shifa.oms.reporting.domain.TabularData;
import com.shifa.oms.reporting.dto.ReportResponse;
import com.shifa.oms.reporting.dto.ReportSummary;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * Reporting and export API (Req 20.1&ndash;20.4).
 *
 * <p>Report reads are open to {@code ADMIN}, {@code ACCOUNTANT}, and
 * {@code SALESPERSON}; the service scopes a salesperson to their own orders
 * automatically (Req 5.5), so the salesperson-wise report a salesperson sees
 * contains only their sales.
 *
 * <ul>
 *   <li>{@code GET /api/reports/&#123;type&#125;?from=&to=} &mdash; a report as JSON
 *       (type = daily|monthly|product|state|salesperson), restricted to the
 *       optional date window (Req 20.1&ndash;20.3).</li>
 *   <li>{@code GET /api/reports/export?type=&format=xlsx|pdf&from=&to=} &mdash; the
 *       same report as an Excel or PDF download (Req 20.4).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReportService reportService;
    private final ExcelReportExporter excelExporter;
    private final PdfReportExporter pdfExporter;
    private final AuditService auditService;

    public ReportController(ReportService reportService,
                            ExcelReportExporter excelExporter,
                            PdfReportExporter pdfExporter,
                            AuditService auditService) {
        this.reportService = reportService;
        this.excelExporter = excelExporter;
        this.pdfExporter = pdfExporter;
        this.auditService = auditService;
    }

    /** A report as JSON, restricted to the optional date window (Req 20.1&ndash;20.3). */
    @GetMapping("/{type}")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON','CA')")
    public ReportResponse report(
            @PathVariable String type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return reportService.generate(parseType(type), from, to);
    }

    /** The current report exported as an Excel or PDF file (Req 20.4). */
    @GetMapping("/export")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','SALESPERSON','CA')")
    public ResponseEntity<byte[]> export(
            @RequestParam String type,
            @RequestParam(defaultValue = "xlsx") String format,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        ReportType reportType = parseType(type);
        // Generate once so the PDF can carry the KPI summary alongside the table.
        ReportResponse report = reportService.generate(reportType, from, to);
        TabularData table = new TabularData(report.headers(), report.rows());
        String label = reportLabel(reportType);
        String subtitle = rangeSubtitle(from, to);
        // A downloaded report can hold customer names and mobiles, so each download is on the record.
        auditService.record(AuditActions.REPORT_EXPORTED, AuditActions.ENTITY_REPORT, reportType.name(),
                "Exported " + label + " as " + format.trim().toLowerCase() + " (" + subtitle + ")");
        // The per-module reports (expenses, purchase orders, returns, stock) have no sales summary:
        // their summary is all zeros, and printing "Total Revenue 0 / Orders 0" above a table of
        // real rows would be misleading.
        ReportSummary pdfSummary = reportType.isModuleReport() ? null : report.summary();
        // e.g. shifa-daily-sales-report_2026-10-02_to_2026-10-31.pdf — self-describing, no renaming.
        // Both files carry the TOTAL row and the notes shown on screen.
        return switch (format.trim().toLowerCase()) {
            case "xlsx", "excel" -> fileResponse(
                    excelExporter.exportReport(reportType.name(), table, report.totals(), report.notes()), XLSX,
                    ReportFilenames.of(label, from, to, "xlsx"));
            case "pdf" -> fileResponse(
                    pdfExporter.export(label, subtitle, pdfSummary, table, report.totals(), report.notes()),
                    MediaType.APPLICATION_PDF, ReportFilenames.of(label, from, to, "pdf"));
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "UNSUPPORTED_FORMAT",
                    "Unsupported export format: " + format + " (expected xlsx or pdf).");
        };
    }

    private ResponseEntity<byte[]> fileResponse(byte[] body, MediaType contentType, String filename) {
        return ResponseEntity.ok()
                .contentType(contentType)
                .header(HttpHeaders.CONTENT_DISPOSITION, ReportFilenames.contentDisposition(filename))
                .body(body);
    }

    private static ReportType parseType(String type) {
        try {
            return ReportType.from(type);
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_REPORT_TYPE", e.getMessage());
        }
    }

    /** A human report title used as the PDF heading (e.g. "Customer-wise Report"). */
    private static String reportLabel(ReportType type) {
        return switch (type) {
            case DAILY -> "Daily Sales Report";
            case WEEKLY -> "Weekly Sales Report";
            case MONTHLY -> "Monthly Sales Report";
            case PRODUCT -> "Product-wise Report";
            case STATE -> "State-wise Report";
            case CUSTOMER -> "Customer-wise Report";
            case SALESPERSON -> "Salesperson-wise Report";
            case SALESPERSON_SUMMARY -> "Salesperson Summary Report";
            case SALESPERSON_PRODUCT -> "Salesperson \u00d7 Product Report";
            case EXECUTIVE_PRODUCT_DETAIL -> "Sales Executive \u00d7 Product Detail";
            case EXECUTIVE_PRODUCT_MATRIX -> "Sales Executive Product Tracker";
            case TOP_EXECUTIVES_BY_CATEGORY -> "Top Sales Executives by Category";
            case TOP_EXECUTIVES_BY_PRODUCT -> "Top Sales Executives by Product";
            case ORDERS_BY_LEAD_SOURCE -> "Orders by Lead Source";
            case ORDERS_BY_STATUS -> "Orders by Status";
            case ORDERS_BY_SALESPERSON -> "Orders by Salesperson";
            case ORDERS_BY_PAYMENT_METHOD -> "Orders by Payment Method";
            case DELIVERY_OUTCOME -> "Delivery Outcome Report";
            case PAYMENTS -> "Daily Payments Report";
            case OUTSTANDING -> "Outstanding Dues Report";
            case COD_REMITTANCE -> "Pending from Courier";
            case EXPENSES -> "Expenses Report";
            case PURCHASE_ORDERS -> "Purchase Orders Report";
            case RETURNS -> "Returns & Refunds Report";
            case STOCK -> "Stock Movements Report";
        };
    }

    private static final DateTimeFormatter RANGE_FMT = DateTimeFormatter.ofPattern("dd MMM yyyy");

    /** A friendly date-range subtitle for the PDF header (e.g. "01 Jun 2026 to 30 Jun 2026"). */
    private static String rangeSubtitle(LocalDate from, LocalDate to) {
        if (from == null && to == null) {
            return "All time";
        }
        if (from != null && to != null) {
            return from.format(RANGE_FMT) + " to " + to.format(RANGE_FMT);
        }
        return from != null ? "From " + from.format(RANGE_FMT) : "Up to " + to.format(RANGE_FMT);
    }
}

