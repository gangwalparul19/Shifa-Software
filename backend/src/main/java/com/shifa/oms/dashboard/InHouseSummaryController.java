package com.shifa.oms.dashboard;

import com.shifa.oms.dashboard.dto.InHouseSummaryResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The live in-house ("Ishika Enterprise") delivery tracker
 * ({@code GET /api/admin/dashboard/in-house}, ADMIN only): where each in-house order
 * is, the COD still to collect, and the COD already collected but not yet settled.
 */
@RestController
@RequestMapping("/api/admin/dashboard")
@PreAuthorize("hasRole('ADMIN')")
public class InHouseSummaryController {

    private final InHouseSummaryService service;

    public InHouseSummaryController(InHouseSummaryService service) {
        this.service = service;
    }

    @GetMapping("/in-house")
    public InHouseSummaryResponse inHouse() {
        return service.summary();
    }
}
