package com.shifa.oms.order.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * The reason an ADMIN gives when deleting or restoring an order. It is mandatory because it is
 * the first thing anyone reads in the audit trail later.
 */
public record OrderDeletionRequest(
        @NotBlank(message = "A reason is required.")
        @Size(max = 500, message = "The reason must be at most 500 characters.")
        String reason
) {
}
