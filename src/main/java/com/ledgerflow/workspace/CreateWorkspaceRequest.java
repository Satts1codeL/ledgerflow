package com.ledgerflow.workspace;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Request payload for creating a new workspace.
 */
public record CreateWorkspaceRequest(
        @NotBlank(message = "name is required")
        @Size(max = 150, message = "name must not exceed 150 characters")
        String name,

        @Pattern(regexp = "^[A-Z]{3}$", message = "currencyCode must be a 3-letter ISO-4217 code")
        String currencyCode,

        @DecimalMin(value = "0.00", inclusive = true, message = "receiptRequiredThreshold must be greater than or equal to 0")
        @Digits(integer = 15, fraction = 2, message = "receiptRequiredThreshold must have at most 2 decimal places")
        BigDecimal receiptRequiredThreshold
) {
    public CreateWorkspaceRequest {
        if (name != null) {
            name = name.trim();
        }
        if (currencyCode == null || currencyCode.isBlank()) {
            currencyCode = "INR";
        } else {
            currencyCode = currencyCode.trim().toUpperCase(Locale.ROOT);
        }
    }
}
