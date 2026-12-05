package com.ledgerflow.workspace;

import com.ledgerflow.auth.CurrentUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * REST endpoints for multi-workspace tenancy, policy configuration, and membership RBAC.
 */
@RestController
@RequestMapping("/api/v1/workspaces")
public class WorkspaceController {

    private final WorkspaceService workspaceService;
    private final CurrentUser currentUser;

    public WorkspaceController(WorkspaceService workspaceService, CurrentUser currentUser) {
        this.workspaceService = workspaceService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceResponse createWorkspace(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateWorkspaceRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.createWorkspace(callerUserId, request);
    }

    @GetMapping
    public List<WorkspaceResponse> listMyWorkspaces(@AuthenticationPrincipal Jwt jwt) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.listMyWorkspaces(callerUserId);
    }

    @GetMapping("/{workspaceId}")
    public WorkspaceResponse getWorkspace(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.getWorkspace(workspaceId, callerUserId);
    }

    @PatchMapping("/{workspaceId}/policy")
    public WorkspaceResponse updatePolicy(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @Valid @RequestBody UpdateWorkspacePolicyRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.updatePolicy(workspaceId, callerUserId, request);
    }

    @GetMapping("/{workspaceId}/members")
    public List<WorkspaceMemberResponse> listMembers(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.listMembers(workspaceId, callerUserId);
    }

    @PostMapping("/{workspaceId}/members")
    @ResponseStatus(HttpStatus.CREATED)
    public WorkspaceMemberResponse addMember(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @Valid @RequestBody AddWorkspaceMemberRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.addMember(workspaceId, callerUserId, request);
    }

    @PatchMapping("/{workspaceId}/members/{userId}")
    public WorkspaceMemberResponse updateMemberRole(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID userId,
            @Valid @RequestBody UpdateMemberRoleRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return workspaceService.updateMemberRole(workspaceId, callerUserId, userId, request);
    }

    @DeleteMapping("/{workspaceId}/members/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeMember(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID userId
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        workspaceService.removeMember(workspaceId, callerUserId, userId);
    }
}
