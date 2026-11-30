package com.shifa.oms.shippingfailure;

import com.shifa.oms.auth.CurrentUserService;
import com.shifa.oms.order.BulkOrderService;
import com.shifa.oms.order.dto.BulkActionResult;
import com.shifa.oms.order.dto.BulkOrderIdsRequest;
import com.shifa.oms.performance.PerformancePeriod;
import com.shifa.oms.shippingfailure.dto.ShippingFailuresResponse;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * The admin "Shipping failures" page: QuikShip courier orders whose shipment could not be booked, and
 * the action that moves them to in-house (Ishika Enterprise) delivery. ADMIN only.
 */
@RestController
@RequestMapping("/api/admin/shipping-failures")
@PreAuthorize("hasRole('ADMIN')")
public class ShippingFailureController {

    private final ShippingFailureService service;
    private final BulkOrderService bulkOrderService;
    private final CurrentUserService currentUserService;

    public ShippingFailureController(ShippingFailureService service,
                                     BulkOrderService bulkOrderService,
                                     CurrentUserService currentUserService) {
        this.service = service;
        this.bulkOrderService = bulkOrderService;
        this.currentUserService = currentUserService;
    }

    /**
     * The failures, most recent first. {@code period} is TODAY, YESTERDAY, LAST_7_DAYS, WEEK, MONTH,
     * LAST_MONTH, OVERALL (the default: every open failure) or CUSTOM, which needs {@code from} and
     * {@code to} (both days included).
     */
    @GetMapping
    public ShippingFailuresResponse list(
            @RequestParam(required = false) String period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        PerformancePeriod chosen = (period == null || period.isBlank())
                ? PerformancePeriod.OVERALL
                : PerformancePeriod.parse(period);
        return service.list(chosen, from, to, page, size);
    }

    /**
     * Moves the selected failed orders to in-house delivery. Partial success: every id is either moved
     * or skipped with a reason (for example the courier already has it).
     */
    @PostMapping("/move-to-in-house")
    public BulkActionResult moveToInHouse(@Valid @RequestBody BulkOrderIdsRequest request) {
        return bulkOrderService.bulkMoveFailedShipmentsToInHouse(
                request.ids(), currentUserService.requireCurrentUser());
    }
}
