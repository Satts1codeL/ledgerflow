package com.ledgerflow.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity mapped to the {@code workspace_members} table.
 */
@Entity
@Table(name = "workspace_members")
public class WorkspaceMemberEntity {

    @EmbeddedId
    private WorkspaceMemberId id;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private WorkspaceRole role;

    @Column(name = "joined_at", nullable = false, updatable = false)
    private Instant joinedAt;

    protected WorkspaceMemberEntity() {
    }

    public WorkspaceMemberEntity(WorkspaceMemberId id, WorkspaceRole role) {
        this.id = id;
        this.role = role;
    }

    @PrePersist
    void prePersist() {
        if (this.joinedAt == null) {
            this.joinedAt = Instant.now();
        }
    }

    public void changeRole(WorkspaceRole role) {
        this.role = role;
    }

    public WorkspaceMemberId getId() {
        return id;
    }

    public UUID getWorkspaceId() {
        return id != null ? id.getWorkspaceId() : null;
    }

    public UUID getUserId() {
        return id != null ? id.getUserId() : null;
    }

    public WorkspaceRole getRole() {
        return role;
    }

    public Instant getJoinedAt() {
        return joinedAt;
    }
}
