package com.ledgerflow.workspace;

import jakarta.validation.constraints.NotNull;

/**
 * Request payload for updating a workspace member's role.
 */
public record UpdateMemberRoleRequest(
        @NotNull(message = "role is required")
        WorkspaceRole role
) {
}
