package com.ledgerflow.workspace;

import com.ledgerflow.auth.UserEntity;
import com.ledgerflow.auth.UserRepository;
import com.ledgerflow.common.exception.ConflictException;
import com.ledgerflow.common.exception.ForbiddenOperationException;
import com.ledgerflow.common.exception.ResourceNotFoundException;
import com.ledgerflow.common.exception.UnauthorizedException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Manages workspace lifecycle, policy configuration, and per-workspace RBAC memberships.
 */
@Service
public class WorkspaceService {

    private static final String DEFAULT_CURRENCY = "INR";
    private static final BigDecimal DEFAULT_RECEIPT_THRESHOLD = new BigDecimal("500.00");

    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceMemberRepository workspaceMemberRepository;
    private final WorkspaceAccessGuard workspaceAccessGuard;
    private final UserRepository userRepository;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            WorkspaceMemberRepository workspaceMemberRepository,
            WorkspaceAccessGuard workspaceAccessGuard,
            UserRepository userRepository
    ) {
        this.workspaceRepository = workspaceRepository;
        this.workspaceMemberRepository = workspaceMemberRepository;
        this.workspaceAccessGuard = workspaceAccessGuard;
        this.userRepository = userRepository;
    }

    @Transactional
    public WorkspaceResponse createWorkspace(UUID callerUserId, CreateWorkspaceRequest request) {
        if (!userRepository.existsById(callerUserId)) {
            throw new UnauthorizedException("User account not found");
        }

        String currencyCode = normalizeCurrency(request.currencyCode());
        BigDecimal threshold = request.receiptRequiredThreshold() != null
                ? request.receiptRequiredThreshold()
                : DEFAULT_RECEIPT_THRESHOLD;

        WorkspaceEntity workspace = new WorkspaceEntity(request.name().trim(), currencyCode, threshold);
        WorkspaceEntity savedWorkspace = workspaceRepository.saveAndFlush(workspace);

        WorkspaceMemberEntity creatorMembership = new WorkspaceMemberEntity(
                new WorkspaceMemberId(savedWorkspace.getId(), callerUserId),
                WorkspaceRole.ADMIN
        );
        workspaceMemberRepository.saveAndFlush(creatorMembership);

        return WorkspaceResponse.from(savedWorkspace, WorkspaceRole.ADMIN);
    }

    @Transactional(readOnly = true)
    public List<WorkspaceResponse> listMyWorkspaces(UUID callerUserId) {
        return workspaceMemberRepository.findWorkspacesWithRoleByUserId(callerUserId)
                .stream()
                .map(view -> WorkspaceResponse.from(view.workspace(), view.role()))
                .toList();
    }

    @Transactional(readOnly = true)
    public WorkspaceResponse getWorkspace(UUID workspaceId, UUID callerUserId) {
        WorkspaceMemberEntity member = workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        return WorkspaceResponse.from(workspace, member.getRole());
    }

    @Transactional
    public WorkspaceResponse updatePolicy(
            UUID workspaceId,
            UUID callerUserId,
            UpdateWorkspacePolicyRequest request
    ) {
        WorkspaceMemberEntity member = workspaceAccessGuard.requireAnyRole(
                workspaceId,
                callerUserId,
                WorkspaceRole.ADMIN
        );
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        if (request.name() != null) {
            workspace.updateName(request.name().trim());
        }
        if (request.receiptRequiredThreshold() != null) {
            workspace.updateReceiptRequiredThreshold(request.receiptRequiredThreshold());
        }

        WorkspaceEntity saved = workspaceRepository.saveAndFlush(workspace);
        return WorkspaceResponse.from(saved, member.getRole());
    }

    @Transactional(readOnly = true)
    public List<WorkspaceMemberResponse> listMembers(UUID workspaceId, UUID callerUserId) {
        workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        return workspaceMemberRepository.findMemberDetailsByWorkspaceId(workspaceId);
    }

    @Transactional
    public WorkspaceMemberResponse addMember(
            UUID workspaceId,
            UUID callerUserId,
            AddWorkspaceMemberRequest request
    ) {
        workspaceAccessGuard.requireAnyRole(workspaceId, callerUserId, WorkspaceRole.ADMIN);
        lockWorkspaceAndVerifyAdmin(workspaceId, callerUserId);

        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        UserEntity targetUser = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));

        WorkspaceMemberId memberId = new WorkspaceMemberId(workspaceId, targetUser.getId());
        if (workspaceMemberRepository.existsById(memberId)) {
            throw new ConflictException("User is already a member of this workspace");
        }

        try {
            WorkspaceMemberEntity saved = workspaceMemberRepository.saveAndFlush(
                    new WorkspaceMemberEntity(memberId, request.role())
            );
            return WorkspaceMemberResponse.from(saved, targetUser);
        } catch (DataIntegrityViolationException ex) {
            throw new ConflictException("User is already a member of this workspace", ex);
        }
    }

    @Transactional
    public WorkspaceMemberResponse updateMemberRole(
            UUID workspaceId,
            UUID callerUserId,
            UUID targetUserId,
            UpdateMemberRoleRequest request
    ) {
        workspaceAccessGuard.requireAnyRole(workspaceId, callerUserId, WorkspaceRole.ADMIN);
        lockWorkspaceAndVerifyAdmin(workspaceId, callerUserId);

        WorkspaceMemberEntity targetMember = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspaceId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace member not found"));

        if (targetMember.getRole() == WorkspaceRole.ADMIN && request.role() != WorkspaceRole.ADMIN) {
            long adminCount = workspaceMemberRepository.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.ADMIN);
            if (adminCount <= 1) {
                throw new ConflictException("Cannot demote the last workspace admin");
            }
        }

        targetMember.changeRole(request.role());
        WorkspaceMemberEntity saved = workspaceMemberRepository.saveAndFlush(targetMember);

        UserEntity targetUser = userRepository.findById(targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User account not found"));
        return WorkspaceMemberResponse.from(saved, targetUser);
    }

    @Transactional
    public void removeMember(UUID workspaceId, UUID callerUserId, UUID targetUserId) {
        workspaceAccessGuard.requireAnyRole(workspaceId, callerUserId, WorkspaceRole.ADMIN);
        lockWorkspaceAndVerifyAdmin(workspaceId, callerUserId);

        WorkspaceMemberEntity targetMember = workspaceMemberRepository
                .findByWorkspaceIdAndUserId(workspaceId, targetUserId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace member not found"));

        if (targetMember.getRole() == WorkspaceRole.ADMIN) {
            long adminCount = workspaceMemberRepository.countByWorkspaceIdAndRole(workspaceId, WorkspaceRole.ADMIN);
            if (adminCount <= 1) {
                throw new ConflictException("Cannot remove the last workspace admin");
            }
        }

        workspaceMemberRepository.delete(targetMember);
    }

    private void lockWorkspaceAndVerifyAdmin(UUID workspaceId, UUID callerUserId) {
        workspaceRepository.findByIdForUpdate(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        if (!workspaceMemberRepository.existsByWorkspaceIdAndUserIdAndRole(
                workspaceId,
                callerUserId,
                WorkspaceRole.ADMIN
        )) {
            throw new ForbiddenOperationException("Insufficient permissions for this workspace operation");
        }
    }

    private String normalizeCurrency(String currencyCode) {
        if (currencyCode == null || currencyCode.isBlank()) {
            return DEFAULT_CURRENCY;
        }
        return currencyCode.trim().toUpperCase(Locale.ROOT);
    }
}
