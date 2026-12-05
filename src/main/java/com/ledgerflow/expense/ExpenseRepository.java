package com.ledgerflow.expense;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;
import java.util.UUID;

/**
 * Persistence gateway for workspace-scoped expenses.
 */
public interface ExpenseRepository extends JpaRepository<ExpenseEntity, UUID>, JpaSpecificationExecutor<ExpenseEntity> {

    Optional<ExpenseEntity> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
}
