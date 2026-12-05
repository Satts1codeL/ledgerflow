package com.ledgerflow.expense;

/**
 * Lifecycle states of an expense across Submitter, Manager, and Finance review.
 */
public enum ExpenseStatus {
    DRAFT,
    PENDING_MANAGER,
    PENDING_FINANCE,
    CHANGES_REQUESTED,
    APPROVED,
    REJECTED
}
