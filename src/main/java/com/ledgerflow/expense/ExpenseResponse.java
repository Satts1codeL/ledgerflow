package com.ledgerflow.expense;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * API representation of an expense, serializing monetary amounts as plain decimal strings.
 */
public record ExpenseResponse(
        UUID id,
        UUID workspaceId,
        UUID submitterId,
        String title,
        String merchant,
        String category,
        String amount,
        String currencyCode,
        LocalDate expenseDate,
        String description,
        ExpenseStatus status,
        int revision,
        Long version,
        Instant createdAt,
        Instant updatedAt
) {
    public static ExpenseResponse from(ExpenseEntity expense) {
        return new ExpenseResponse(
                expense.getId(),
                expense.getWorkspaceId(),
                expense.getSubmitterId(),
                expense.getTitle(),
                expense.getMerchant(),
                expense.getCategory(),
                formatAmount(expense.getAmount()),
                expense.getCurrencyCode(),
                expense.getExpenseDate(),
                expense.getDescription(),
                expense.getStatus(),
                expense.getRevision(),
                expense.getVersion(),
                expense.getCreatedAt(),
                expense.getUpdatedAt()
        );
    }

    static String formatAmount(BigDecimal value) {
        if (value == null) {
            return null;
        }
        int targetScale = Math.max(2, value.stripTrailingZeros().scale());
        return value.setScale(targetScale, RoundingMode.UNNECESSARY).toPlainString();
    }
}
