package com.ledgerflow.expense;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Request payload for editing an expense in DRAFT or CHANGES_REQUESTED status.
 */
public record UpdateExpenseRequest(
        @NotBlank(message = "title is required")
        @Size(max = 200, message = "title must not exceed 200 characters")
        String title,

        @NotBlank(message = "merchant is required")
        @Size(max = 150, message = "merchant must not exceed 150 characters")
        String merchant,

        @NotBlank(message = "category is required")
        @Size(max = 50, message = "category must not exceed 50 characters")
        String category,

        @NotNull(message = "amount is required")
        @DecimalMin(value = "0.01", inclusive = true, message = "amount must be at least 0.01")
        @Digits(integer = 15, fraction = 2, message = "amount must have at most 2 decimal places")
        BigDecimal amount,

        @NotNull(message = "expenseDate is required")
        @PastOrPresent(message = "expenseDate cannot be in the future")
        LocalDate expenseDate,

        @Size(max = 2000, message = "description must not exceed 2000 characters")
        String description
) {
    public UpdateExpenseRequest {
        if (title != null) {
            title = title.trim();
        }
        if (merchant != null) {
            merchant = merchant.trim();
        }
        if (category != null) {
            category = category.trim().toUpperCase(Locale.ROOT);
        }
        if (description != null) {
            description = description.isBlank() ? null : description.trim();
        }
    }
}
