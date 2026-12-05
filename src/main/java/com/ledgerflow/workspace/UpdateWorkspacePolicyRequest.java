package com.ledgerflow.workspace;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request payload for updating workspace policy settings (ADMIN only).
 */
public record UpdateWorkspacePolicyRequest(
        @Size(max = 150, message = "name must not exceed 150 characters")
        @Pattern(regexp = ".*\\S.*", message = "Workspace name must not be blank")
        String name,

        @DecimalMin(value = "0.00", inclusive = true, message = "receiptRequiredThreshold must be greater than or equal to 0")
        @Digits(integer = 15, fraction = 2, message = "receiptRequiredThreshold must have at most 2 decimal places")
        BigDecimal receiptRequiredThreshold
) {
    public UpdateWorkspacePolicyRequest {
        if (name != null) {
            name = name.trim();
        }
    }
}
