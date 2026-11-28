package com.shifa.oms.platform.summary;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin controls for the nightly sales summary tables: rebuild them now (after restoring a backup or
 * loading old data) and see when they were last built. Everything else reads them through
 * {@link SalesSummaryService}.
 */
@RestController
@RequestMapping("/api/admin/summary")
@PreAuthorize("hasRole('ADMIN')")
public class SalesSummaryController {

    private final SalesSummaryService summaryService;

    public SalesSummaryController(SalesSummaryService summaryService) {
        this.summaryService = summaryService;
    }

    /** What the latest rebuild in this server process produced, or {@code built:false} before the first one. */
    @GetMapping("/status")
    public Status status() {
        SalesSummaryService.RebuildResult last = summaryService.lastResult();
        return new Status(last != null, last);
    }

    /** Rebuilds both tables from the orders table right now (takes a few seconds per year of orders). */
    @PostMapping("/rebuild")
    public Status rebuild() {
        SalesSummaryService.RebuildResult result = summaryService.rebuildAll();
        return new Status(result != null, result);
    }

    /** Response body for both endpoints. */
    public record Status(boolean built, SalesSummaryService.RebuildResult lastRebuild) {
    }
}
