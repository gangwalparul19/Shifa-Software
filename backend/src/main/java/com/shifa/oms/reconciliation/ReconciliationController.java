package com.shifa.oms.reconciliation;

import com.shifa.oms.audit.AuditActions;
import com.shifa.oms.audit.AuditService;
import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.CurrentUserService;
import com.shifa.oms.common.PageRequests;
import com.shifa.oms.common.PageResponse;
import com.shifa.oms.common.ValidationException;
import com.shifa.oms.reconciliation.domain.ReceivableType;
import com.shifa.oms.reconciliation.dto.CourierSummaryResponse;
import com.shifa.oms.reconciliation.dto.ReceivableResponse;
import com.shifa.oms.reconciliation.dto.RemittanceBatchLineResponse;
import com.shifa.oms.reconciliation.dto.RemittanceBatchResponse;
import com.shifa.oms.reconciliation.dto.RemittanceImportResponse;
import com.shifa.oms.reconciliation.dto.RemittanceReportSummaryResponse;
import com.shifa.oms.reconciliation.dto.SegregationResponse;
import com.shifa.oms.reconciliation.dto.SettleReceivableRequest;
import com.shifa.oms.reconciliation.dto.UnsettledCodResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * COD and loss reconciliation dashboard API (Req 17.4, 18.1&ndash;18.6).
 *
 * <p>All endpoints are restricted to {@code ACCOUNTANT} and {@code ADMIN}: the
 * reconciliation dashboard is financial data an accountant works with, and the
 * admin has full access (Req 5.4). The server is authoritative; the Angular
 * route guard only mirrors this for UX.
 *
 * <ul>
 *   <li>{@code GET /api/recon/receivables?courier=&type=} — list receivables,
 *       filterable by courier company and type (Req 18.1&ndash;18.3).</li>
 *   <li>{@code GET /api/recon/summary} — per-courier COD/claim outstanding totals
 *       (Req 18.1, 18.2, 18.6).</li>
 *   <li>{@code GET /api/recon/cod/unsettled} — delivered COD orders whose
 *       receivable is not yet settled (Req 18.3).</li>
 *   <li>{@code GET /api/recon/segregation} — prepaid vs COD segregation
 *       (Req 18.4).</li>
 *   <li>{@code GET /api/recon/claims/pending} — unsettled claims that need filing
 *       (Req 17.4).</li>
 *   <li>{@code POST /api/recon/receivables/&#123;id&#125;/settle} — mark a receivable
 *       settled, idempotently (Req 18.5).</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/recon")
@PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT','CA')")
public class ReconciliationController {

    /** Whitelist of API sort fields → JPA properties for the receivables table. */
    private static final Map<String, String> SORT_WHITELIST = Map.of(
            "createdAt", "createdAt",
            "amount", "amount",
            "type", "type",
            "settled", "settled");

    private static final Sort DEFAULT_SORT =
            Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));

    private final ReconciliationService reconciliationService;
    private final RemittanceImportService remittanceImportService;
    private final RemittanceReportService remittanceReportService;
    private final CodAgingService codAgingService;
    private final CurrentUserService currentUserService;
    private final AuditService auditService;

    public ReconciliationController(ReconciliationService reconciliationService,
                                    RemittanceImportService remittanceImportService,
                                    RemittanceReportService remittanceReportService,
                                    CodAgingService codAgingService,
                                    CurrentUserService currentUserService,
                                    AuditService auditService) {
        this.reconciliationService = reconciliationService;
        this.remittanceImportService = remittanceImportService;
        this.remittanceReportService = remittanceReportService;
        this.codAgingService = codAgingService;
        this.currentUserService = currentUserService;
        this.auditService = auditService;
    }

    /**
     * List receivables, filterable by courier company and type (Req 18.1&ndash;18.3).
     *
     * <p>Retained as-is (returns a bare array) for backward compatibility with
     * existing callers; the Wave 2 paged table uses {@link #receivablesPage} instead.
     */
    @GetMapping("/receivables")
    public List<ReceivableResponse> receivables(
            @RequestParam(required = false) Long courier,
            @RequestParam(required = false) ReceivableType type) {
        return reconciliationService.listReceivables(courier, type);
    }

    /**
     * Server-side paged / sorted / filtered receivables list backing the Wave 2
     * reconciliation table (ROADMAP 2.2). Returns the {@link PageResponse} envelope.
     *
     * @param courier restrict to a courier company id (optional)
     * @param type    COD_RECEIVABLE / CLAIM_RECEIVABLE (optional)
     * @param settled restrict to settled/unsettled rows (optional)
     * @param q       free-text order match over code / customer / mobile / id / AWB (optional)
     * @param from    inclusive {@code created_at} lower-bound date, ISO {@code yyyy-MM-dd} (optional)
     * @param to      inclusive {@code created_at} upper-bound date, ISO {@code yyyy-MM-dd} (optional)
     * @param page    zero-based page index (default 0)
     * @param size    page size (default 20, capped at 100)
     * @param sort    {@code field,dir} — one of createdAt/amount/type/settled
     */
    @GetMapping("/receivables/page")
    public PageResponse<ReceivableResponse> receivablesPage(
            @RequestParam(required = false) Long courier,
            @RequestParam(required = false) ReceivableType type,
            @RequestParam(required = false) Boolean settled,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {
        Pageable pageable = PageRequests.of(page, size, sort, SORT_WHITELIST, DEFAULT_SORT);
        return PageResponse.of(
                reconciliationService.listReceivables(courier, type, settled, q, from, to, pageable));
    }

    /** Per-courier COD/claim outstanding summary (Req 18.1, 18.2, 18.6). */
    @GetMapping("/summary")
    public List<CourierSummaryResponse> summary() {
        return reconciliationService.perCourierSummary();
    }

    /** Delivered COD orders whose receivable is unsettled (Req 18.3). */
    @GetMapping("/cod/unsettled")
    public List<UnsettledCodResponse> unsettledCod() {
        return reconciliationService.unsettledCod();
    }

    /**
     * COD aging summary (cod-aging enhancement): unsettled COD grouped into aging
     * buckets (0–7 / 8–15 / 16–30 / 30+ days) plus a courier-SLA flag for money
     * owed beyond the expected payout window, so the accountant/CA can see what to
     * chase and how overdue it is. Read-only.
     */
    @GetMapping("/cod-aging")
    public com.shifa.oms.reconciliation.dto.CodAgingResponse codAging() {
        return codAgingService.aging();
    }

    /**
     * One-tap collectible summary (ENHANCEMENT 1.4): what the courier still owes
     * us (unsettled COD + the over-SLA chase figure) versus what customers still
     * owe directly, plus pending loss claims — the clean "what's left to collect"
     * panel shown after a remittance import. Composes the COD aging with the
     * order/receivable ledgers. Read-only.
     */
    @GetMapping("/collectible-summary")
    public com.shifa.oms.reconciliation.dto.CollectibleSummaryResponse collectibleSummary() {
        return reconciliationService.collectibleSummary(codAgingService.aging());
    }

    /** Prepaid vs COD segregation of fulfilled orders (Req 18.4). */
    @GetMapping("/segregation")
    public SegregationResponse segregation() {
        return reconciliationService.segregation();
    }

    /** Unsettled claims that need filing against their courier/AWB (Req 17.4). */
    @GetMapping("/claims/pending")
    public List<ReceivableResponse> pendingClaims() {
        return reconciliationService.pendingClaims();
    }

    /**
     * Mark a receivable settled with an optional date; idempotent (Req 18.5). Settling money is an
     * operational action, so the read-only CA (admitted by the class guard) is refused, and every
     * settlement leaves an audit entry.
     */
    @PostMapping("/receivables/{id}/settle")
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public ReceivableResponse settle(
            @PathVariable Long id,
            @RequestBody(required = false) SettleReceivableRequest request) {
        LocalDate date = request != null ? request.date() : null;
        ReceivableResponse settled = reconciliationService.settle(id, date);
        auditService.record(AuditActions.RECEIVABLE_SETTLED, AuditActions.ENTITY_RECEIVABLE,
                String.valueOf(id), "Settled receivable " + id + (date != null ? " on " + date : ""));
        return settled;
    }

    /**
     * Imports (or previews) a courier COD remittance sheet — CSV or a real Excel
     * workbook ({@code .xlsx}/{@code .xls}) — auto-matching each row by AWB/order
     * code/QuikShipX client-order-id to an order and settling its COD receivable
     * (creating one first, via a Delivered/COD_Collected catch-up, when the
     * order never received a courier delivery webhook) when the amount agrees
     * (enhancement: "courier remittance import & auto-match"). Restricted to
     * ADMIN + ACCOUNTANT (not CA — settling money is an operational action,
     * unlike the class-level read access).
     *
     * @param file   the multipart CSV/Excel file (required; header needs an
     *               amount column and at least one of an AWB/order-code/client-
     *               order-id column — see {@link RemittanceImportService})
     * @param dryRun when true (default), match + report only; when false, settle
     *               every row that cleanly matches
     * @return the aggregate import result with per-row outcomes
     */
    @PostMapping(path = "/remittance/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyRole('ADMIN','ACCOUNTANT')")
    public RemittanceImportResponse importRemittance(
            @RequestParam("file") MultipartFile file,
            @RequestParam(name = "dryRun", defaultValue = "true") boolean dryRun) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException("A CSV file is required.");
        }
        try {
            Long userId = currentUserService.currentUser().map(AuthPrincipal::userId).orElse(null);
            return remittanceImportService.importFile(file.getBytes(), file.getOriginalFilename(), dryRun, userId);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read the uploaded file.", e);
        }
    }

    /**
     * Weekly COD settlement report KPIs (V99): totals over committed remittance
     * imports in the window (defaults to the CURRENT week when both bounds are
     * omitted) plus the courier COD still outstanding. Read-only — CA may view it.
     *
     * @param from inclusive import-date lower bound, ISO {@code yyyy-MM-dd} (optional)
     * @param to   inclusive import-date upper bound, ISO {@code yyyy-MM-dd} (optional)
     */
    @GetMapping("/remittance/summary")
    public RemittanceReportSummaryResponse remittanceSummary(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return remittanceReportService.summary(from, to);
    }

    /**
     * Committed remittance import batches, optionally windowed by import date,
     * newest first — the settlement report's batch listing. Read-only.
     */
    @GetMapping("/remittance/batches")
    public List<RemittanceBatchResponse> remittanceBatches(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return remittanceReportService.batches(from, to);
    }

    /** Per-order lines of one committed remittance batch — the details report. Read-only. */
    @GetMapping("/remittance/batches/{id}/lines")
    public List<RemittanceBatchLineResponse> remittanceBatchLines(@PathVariable Long id) {
        return remittanceReportService.lines(id);
    }

    /**
     * Partially-settled COD orders with a shortfall still outstanding — the
     * "chase next cycle" follow-up list (V99). A short courier remittance settles
     * the remitted part and leaves the shortfall here; these are flagged settled so
     * they do NOT appear on the unsettled-COD list, making this the only place they
     * surface. Read-only.
     */
    @GetMapping("/remittance/partial")
    public List<com.shifa.oms.reconciliation.dto.PartialSettlementResponse> partiallySettled() {
        return remittanceReportService.partiallySettled();
    }
}

