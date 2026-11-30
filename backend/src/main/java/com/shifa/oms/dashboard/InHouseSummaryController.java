package com.shifa.oms.dashboard;

import com.shifa.oms.dashboard.dto.InHouseSummaryResponse;
import com.shifa.oms.performance.PerformancePeriod;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * The in-house ("Ishika Enterprise") delivery tracker
 * ({@code GET /api/admin/dashboard/in-house}, ADMIN only): where each in-house order
 * is, the COD still to collect, and the COD already collected but not yet settled, for the
 * orders placed in the chosen period (today by default).
 */
@RestController
@RequestMapping("/api/admin/dashboard")
@PreAuthorize("hasRole('ADMIN')")
public class InHouseSummaryController {

    private final InHouseSummaryService service;

    public InHouseSummaryController(InHouseSummaryService service) {
        this.service = service;
    }

    /**
     * {@code period} is TODAY (the default when omitted), YESTERDAY, LAST_7_DAYS, WEEK, MONTH,
     * LAST_MONTH, OVERALL or CUSTOM; CUSTOM needs {@code from} and {@code to} (both days included).
     */
    @GetMapping("/in-house")
    public InHouseSummaryResponse inHouse(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        PerformancePeriod chosen = (period == null || period.isBlank())
                ? PerformancePeriod.TODAY
                : PerformancePeriod.parse(period);
        return service.summary(chosen, from, to);
    }
}
