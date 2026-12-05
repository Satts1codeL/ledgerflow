package com.ledgerflow.expense;

import com.ledgerflow.workspace.WorkspaceRole;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Composable JPA specifications enforcing workspace isolation, filters, and role-based draft visibility.
 */
final class ExpenseSpecifications {

    private ExpenseSpecifications() {
    }

    static Specification<ExpenseEntity> listForWorkspace(
            UUID workspaceId,
            WorkspaceRole callerRole,
            UUID callerUserId,
            ExpenseStatus status,
            String normalizedCategory,
            UUID submitterIdFilter
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("workspaceId"), workspaceId));

            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (normalizedCategory != null) {
                predicates.add(cb.equal(root.get("category"), normalizedCategory));
            }

            if (callerRole == WorkspaceRole.SUBMITTER) {
                predicates.add(cb.equal(root.get("submitterId"), callerUserId));
            } else {
                if (submitterIdFilter != null) {
                    predicates.add(cb.equal(root.get("submitterId"), submitterIdFilter));
                }
                predicates.add(cb.or(
                        cb.notEqual(root.get("status"), ExpenseStatus.DRAFT),
                        cb.equal(root.get("submitterId"), callerUserId)
                ));
            }

            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }
}
