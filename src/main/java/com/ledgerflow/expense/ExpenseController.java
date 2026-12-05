package com.ledgerflow.expense;

import com.ledgerflow.auth.CurrentUser;
import com.ledgerflow.common.web.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * REST endpoints for workspace-scoped expense creation, listing, inspection, editing, and deletion.
 */
@RestController
@RequestMapping("/api/v1/workspaces/{workspaceId}/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final CurrentUser currentUser;

    public ExpenseController(ExpenseService expenseService, CurrentUser currentUser) {
        this.expenseService = expenseService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ExpenseResponse createExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @Valid @RequestBody CreateExpenseRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return expenseService.createExpense(workspaceId, callerUserId, request);
    }

    @GetMapping
    public PageResponse<ExpenseResponse> listExpenses(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @RequestParam(required = false) ExpenseStatus status,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) UUID submitterId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return expenseService.listExpenses(workspaceId, callerUserId, status, category, submitterId, pageable);
    }

    @GetMapping("/{expenseId}")
    public ExpenseResponse getExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID expenseId
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return expenseService.getExpense(workspaceId, callerUserId, expenseId);
    }

    @PutMapping("/{expenseId}")
    public ExpenseResponse updateExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID expenseId,
            @Valid @RequestBody UpdateExpenseRequest request
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        return expenseService.updateExpense(workspaceId, callerUserId, expenseId, request);
    }

    @DeleteMapping("/{expenseId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID workspaceId,
            @PathVariable UUID expenseId
    ) {
        UUID callerUserId = currentUser.extractUserId(jwt);
        expenseService.deleteExpense(workspaceId, callerUserId, expenseId);
    }
}
