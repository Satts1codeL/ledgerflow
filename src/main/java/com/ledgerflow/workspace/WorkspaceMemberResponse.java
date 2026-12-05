package com.ledgerflow.workspace;

import com.ledgerflow.auth.UserEntity;

import java.time.Instant;
import java.util.UUID;

/**
 * Workspace member details returned by membership management endpoints.
 */
public record WorkspaceMemberResponse(
        UUID userId,
        String email,
        String fullName,
        WorkspaceRole role,
        Instant joinedAt
) {
    public static WorkspaceMemberResponse from(WorkspaceMemberEntity member, UserEntity user) {
        return new WorkspaceMemberResponse(
                member.getUserId(),
                user.getEmail(),
                user.getFullName(),
                member.getRole(),
                member.getJoinedAt()
        );
    }
}
