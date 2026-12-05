package com.ledgerflow.expense;

import com.ledgerflow.common.exception.BadRequestException;
import com.ledgerflow.common.exception.ConflictException;
import com.ledgerflow.common.exception.ForbiddenOperationException;
import com.ledgerflow.common.exception.ResourceNotFoundException;
import com.ledgerflow.common.web.PageResponse;
import com.ledgerflow.workspace.WorkspaceAccessGuard;
import com.ledgerflow.workspace.WorkspaceEntity;
import com.ledgerflow.workspace.WorkspaceMemberEntity;
import com.ledgerflow.workspace.WorkspaceRepository;
import com.ledgerflow.workspace.WorkspaceRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Manages workspace-scoped expense CRUD operations and role-scoped visibility.
 */
@Service
public class ExpenseService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
            "createdAt",
            "updatedAt",
            "expenseDate",
            "amount",
            "status"
    );

    private final ExpenseRepository expenseRepository;
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceAccessGuard workspaceAccessGuard;

    public ExpenseService(
            ExpenseRepository expenseRepository,
            WorkspaceRepository workspaceRepository,
            WorkspaceAccessGuard workspaceAccessGuard
    ) {
        this.expenseRepository = expenseRepository;
        this.workspaceRepository = workspaceRepository;
        this.workspaceAccessGuard = workspaceAccessGuard;
    }

    @Transactional
    public ExpenseResponse createExpense(
            UUID workspaceId,
            UUID callerUserId,
            CreateExpenseRequest request
    ) {
        workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        WorkspaceEntity workspace = workspaceRepository.findById(workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));

        ExpenseEntity expense = new ExpenseEntity(
                workspaceId,
                callerUserId,
                request.title().trim(),
                request.merchant().trim(),
                normalizeCategory(request.category()),
                request.amount(),
                workspace.getCurrencyCode(),
                request.expenseDate(),
                normalizeDescription(request.description())
        );
        ExpenseEntity saved = expenseRepository.saveAndFlush(expense);
        return ExpenseResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public ExpenseResponse getExpense(UUID workspaceId, UUID callerUserId, UUID expenseId) {
        WorkspaceMemberEntity member = workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        ExpenseEntity expense = loadExpenseInWorkspace(workspaceId, expenseId);

        if (expense.getStatus() == ExpenseStatus.DRAFT) {
            if (!expense.getSubmitterId().equals(callerUserId)) {
                throw new ForbiddenOperationException("Only the submitter can view a draft expense");
            }
        } else if (member.getRole() == WorkspaceRole.SUBMITTER && !expense.getSubmitterId().equals(callerUserId)) {
            throw new ForbiddenOperationException("Submitters can only view their own expenses");
        }

        return ExpenseResponse.from(expense);
    }

    @Transactional(readOnly = true)
    public PageResponse<ExpenseResponse> listExpenses(
            UUID workspaceId,
            UUID callerUserId,
            ExpenseStatus status,
            String category,
            UUID submitterId,
            Pageable pageable
    ) {
        WorkspaceMemberEntity member = workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        if (member.getRole() == WorkspaceRole.SUBMITTER
                && submitterId != null
                && !submitterId.equals(callerUserId)) {
            throw new ForbiddenOperationException("Submitters can only list their own expenses");
        }

        validateSort(pageable.getSort());

        String normalizedCategory = normalizeCategory(category);
        Specification<ExpenseEntity> spec = ExpenseSpecifications.listForWorkspace(
                workspaceId,
                member.getRole(),
                callerUserId,
                status,
                normalizedCategory,
                submitterId
        );

        Pageable boundedPageable = pageable.isPaged()
                ? PageRequest.of(
                        pageable.getPageNumber(),
                        Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                        pageable.getSort()
                )
                : Pageable.unpaged(pageable.getSort());
        Page<ExpenseResponse> page = expenseRepository.findAll(spec, boundedPageable)
                .map(ExpenseResponse::from);
        return PageResponse.from(page);
    }

    @Transactional
    public ExpenseResponse updateExpense(
            UUID workspaceId,
            UUID callerUserId,
            UUID expenseId,
            UpdateExpenseRequest request
    ) {
        workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        ExpenseEntity expense = loadExpenseInWorkspace(workspaceId, expenseId);

        if (!expense.getSubmitterId().equals(callerUserId)) {
            throw new ForbiddenOperationException("Only the submitter can edit this expense");
        }
        if (expense.getStatus() != ExpenseStatus.DRAFT && expense.getStatus() != ExpenseStatus.CHANGES_REQUESTED) {
            throw new ConflictException("Expense can only be edited in DRAFT or CHANGES_REQUESTED status");
        }

        expense.updateDetails(
                request.title().trim(),
                request.merchant().trim(),
                normalizeCategory(request.category()),
                request.amount(),
                request.expenseDate(),
                normalizeDescription(request.description())
        );
        ExpenseEntity saved = expenseRepository.saveAndFlush(expense);
        return ExpenseResponse.from(saved);
    }

    @Transactional
    public void deleteExpense(UUID workspaceId, UUID callerUserId, UUID expenseId) {
        workspaceAccessGuard.requireMember(workspaceId, callerUserId);
        ExpenseEntity expense = loadExpenseInWorkspace(workspaceId, expenseId);

        if (!expense.getSubmitterId().equals(callerUserId)) {
            throw new ForbiddenOperationException("Only the submitter can delete this expense");
        }
        if (expense.getStatus() != ExpenseStatus.DRAFT) {
            throw new ConflictException("Only DRAFT expenses can be deleted");
        }

        expenseRepository.delete(expense);
    }

    private ExpenseEntity loadExpenseInWorkspace(UUID workspaceId, UUID expenseId) {
        return expenseRepository.findByIdAndWorkspaceId(expenseId, workspaceId)
                .orElseThrow(() -> new ResourceNotFoundException("Expense not found"));
    }

    private void validateSort(Sort sort) {
        for (Sort.Order order : sort) {
            if (!ALLOWED_SORT_FIELDS.contains(order.getProperty())) {
                throw new BadRequestException("Unsupported sort field: " + order.getProperty());
            }
        }
    }

    private String normalizeCategory(String category) {
        if (category == null || category.isBlank()) {
            return null;
        }
        return category.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }
        return description.trim();
    }
}
