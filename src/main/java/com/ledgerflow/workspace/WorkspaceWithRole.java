package com.ledgerflow.workspace;

/**
 * Projection pairing a {@link WorkspaceEntity} with the querying user's {@link WorkspaceRole}.
 */
public record WorkspaceWithRole(
        WorkspaceEntity workspace,
        WorkspaceRole role
) {
}
