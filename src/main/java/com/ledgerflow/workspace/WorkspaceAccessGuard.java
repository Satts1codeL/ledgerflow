package com.ledgerflow.workspace;

import com.ledgerflow.common.exception.ForbiddenOperationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Reusable tenant-isolation and per-workspace RBAC guard shared across domain modules.
 */
@Component
public class WorkspaceAccessGuard {

    private final WorkspaceMemberRepository workspaceMemberRepository;

    public WorkspaceAccessGuard(WorkspaceMemberRepository workspaceMemberRepository) {
        this.workspaceMemberRepository = workspaceMemberRepository;
    }

    @Transactional(readOnly = true)
    public WorkspaceMemberEntity requireMember(UUID workspaceId, UUID userId) {
        return workspaceMemberRepository.findByWorkspaceIdAndUserId(workspaceId, userId)
                .orElseThrow(() -> new ForbiddenOperationException("You do not have access to this workspace"));
    }

    @Transactional(readOnly = true)
    public WorkspaceMemberEntity requireAnyRole(UUID workspaceId, UUID userId, WorkspaceRole... allowedRoles) {
        WorkspaceMemberEntity member = requireMember(workspaceId, userId);
        if (allowedRoles != null) {
            for (WorkspaceRole allowed : allowedRoles) {
                if (member.getRole() == allowed) {
                    return member;
                }
            }
        }
        throw new ForbiddenOperationException("Insufficient permissions for this workspace operation");
    }
}
