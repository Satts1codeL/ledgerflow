package com.ledgerflow.workspace;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

/**
 * Workspace representation returned to authenticated members, including the caller's role.
 */
public record WorkspaceResponse(
        UUID id,
        String name,
        String currencyCode,
        String receiptRequiredThreshold,
        WorkspaceRole role,
        Instant createdAt
) {
    public static WorkspaceResponse from(WorkspaceEntity workspace, WorkspaceRole role) {
        return new WorkspaceResponse(
                workspace.getId(),
                workspace.getName(),
                workspace.getCurrencyCode(),
                formatThreshold(workspace.getReceiptRequiredThreshold()),
                role,
                workspace.getCreatedAt()
        );
    }

    static String formatThreshold(BigDecimal value) {
        if (value == null) {
            return null;
        }
        int targetScale = Math.max(2, value.stripTrailingZeros().scale());
        return value.setScale(targetScale, RoundingMode.UNNECESSARY).toPlainString();
    }
}
