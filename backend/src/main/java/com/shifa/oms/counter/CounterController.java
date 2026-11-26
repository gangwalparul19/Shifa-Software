package com.shifa.oms.counter;

import com.shifa.oms.auth.AuthPrincipal;
import com.shifa.oms.auth.CurrentUserService;
import com.shifa.oms.common.ValidationException;
import com.shifa.oms.counter.dto.CounterOrderDetail;
import com.shifa.oms.counter.dto.CounterQueueResponse;
import com.shifa.oms.counter.dto.CounterTodayResponse;
import com.shifa.oms.order.OrderService;
import com.shifa.oms.order.dto.CollectBalanceRequest;
import com.shifa.oms.order.dto.ScreenshotUploadResponse;
import jakarta.validation.Valid;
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

/**
 * The POS receptionist's API ({@code /api/counter}). It is the only order-related API this role
 * can reach, and it only ever returns POS orders. An admin may use it too, for example to finish
 * a sale when no receptionist is on duty.
 */
@RestController
@RequestMapping("/api/counter")
@PreAuthorize("hasAnyRole('POS_RECEPTIONIST','ADMIN')")
public class CounterController {

    private final CounterService counterService;
    private final OrderService orderService;
    private final CurrentUserService currentUserService;

    public CounterController(CounterService counterService,
                             OrderService orderService,
                             CurrentUserService currentUserService) {
        this.counterService = counterService;
        this.orderService = orderService;
        this.currentUserService = currentUserService;
    }

    /** POS orders with a balance to collect, plus paid ones waiting for the payment check. */
    @GetMapping("/queue")
    public CounterQueueResponse queue() {
        return counterService.queue();
    }

    /** One POS order with its items and payments. */
    @GetMapping("/orders/{id}")
    public CounterOrderDetail order(@PathVariable Long id) {
        return counterService.detail(id, currentUserService.requireCurrentUser());
    }

    /** Collect part or all of the balance. The order completes when the total is matched. */
    @PostMapping("/orders/{id}/collect")
    public CounterOrderDetail collect(@PathVariable Long id, @Valid @RequestBody CollectBalanceRequest request) {
        AuthPrincipal collector = currentUserService.requireCurrentUser();
        return counterService.collect(id, request, collector);
    }

    /** Upload one payment screenshot and get its storage key to attach to a collection. */
    @PostMapping(path = "/payment-screenshots", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ScreenshotUploadResponse uploadScreenshot(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new ValidationException("A payment screenshot file is required.");
        }
        try {
            String key = orderService.storePaymentScreenshot(
                    file.getOriginalFilename(), file.getContentType(), file.getBytes());
            return new ScreenshotUploadResponse(key);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read uploaded screenshot", e);
        }
    }

    /** What was collected today: your own collections, or everyone's for an admin. */
    @GetMapping("/today")
    public CounterTodayResponse today() {
        return counterService.today(currentUserService.requireCurrentUser());
    }
}
