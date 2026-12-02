package com.ledgerflow.common.web;

import com.ledgerflow.common.exception.BusinessRuleException;
import com.ledgerflow.common.exception.ConflictException;
import com.ledgerflow.common.exception.ForbiddenOperationException;
import com.ledgerflow.common.exception.ResourceNotFoundException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;

@RestController
@RequestMapping("/test")
class TestErrorController {

    @GetMapping("/ok")
    String ok() {
        return "ok";
    }

    @PostMapping("/validate")
    String validate(@Valid @RequestBody ValidationPayload payload) {
        return "valid";
    }

    @GetMapping("/not-found")
    String notFound() {
        throw new ResourceNotFoundException("Expense 123 not found");
    }

    @GetMapping("/forbidden")
    String forbidden() {
        throw new ForbiddenOperationException("Cannot approve own expense");
    }

    @GetMapping("/conflict")
    String conflict() {
        throw new ConflictException("Expense is already approved");
    }

    @GetMapping("/optimistic-lock")
    String optimisticLock() {
        throw new OptimisticLockingFailureException("Row version mismatch for expense=123");
    }

    @GetMapping("/business-rule")
    String businessRule() {
        throw new BusinessRuleException("Receipt is required for expenses at or above 500.00");
    }

    @GetMapping("/unexpected")
    String unexpected() {
        throw new RuntimeException("Sensitive internal DB connection detail");
    }

    record ValidationPayload(
            @NotBlank(message = "title must not be blank") String title,
            @Positive(message = "amount must be positive") BigDecimal amount
    ) {
    }
}
