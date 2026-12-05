package com.ledgerflow.workspace;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Persistence gateway for workspace memberships.
 */
public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMemberEntity, WorkspaceMemberId> {

    @Query("SELECT m FROM WorkspaceMemberEntity m WHERE m.id.workspaceId = :workspaceId AND m.id.userId = :userId")
    Optional<WorkspaceMemberEntity> findByWorkspaceIdAndUserId(
            @Param("workspaceId") UUID workspaceId,
            @Param("userId") UUID userId
    );

    @Query("SELECT m FROM WorkspaceMemberEntity m WHERE m.id.workspaceId = :workspaceId ORDER BY m.joinedAt ASC")
    List<WorkspaceMemberEntity> findAllByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("SELECT m FROM WorkspaceMemberEntity m WHERE m.id.userId = :userId ORDER BY m.joinedAt ASC")
    List<WorkspaceMemberEntity> findAllByUserId(@Param("userId") UUID userId);

    @Query("SELECT COUNT(m) FROM WorkspaceMemberEntity m WHERE m.id.workspaceId = :workspaceId AND m.role = :role")
    long countByWorkspaceIdAndRole(
            @Param("workspaceId") UUID workspaceId,
            @Param("role") WorkspaceRole role
    );

    @Query("""
            SELECT (COUNT(m) > 0)
            FROM WorkspaceMemberEntity m
            WHERE m.id.workspaceId = :workspaceId
              AND m.id.userId = :userId
              AND m.role = :role
            """)
    boolean existsByWorkspaceIdAndUserIdAndRole(
            @Param("workspaceId") UUID workspaceId,
            @Param("userId") UUID userId,
            @Param("role") WorkspaceRole role
    );

    @Query("""
            SELECT new com.ledgerflow.workspace.WorkspaceMemberResponse(
                m.id.userId,
                u.email,
                u.fullName,
                m.role,
                m.joinedAt
            )
            FROM WorkspaceMemberEntity m
            JOIN UserEntity u ON u.id = m.id.userId
            WHERE m.id.workspaceId = :workspaceId
            ORDER BY m.joinedAt ASC
            """)
    List<WorkspaceMemberResponse> findMemberDetailsByWorkspaceId(@Param("workspaceId") UUID workspaceId);

    @Query("""
            SELECT new com.ledgerflow.workspace.WorkspaceWithRole(w, m.role)
            FROM WorkspaceMemberEntity m
            JOIN WorkspaceEntity w ON w.id = m.id.workspaceId
            WHERE m.id.userId = :userId
            ORDER BY w.createdAt ASC
            """)
    List<WorkspaceWithRole> findWorkspacesWithRoleByUserId(@Param("userId") UUID userId);
}
