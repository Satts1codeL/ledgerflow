package com.ledgerflow.expense;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * JPA entity mapped to the {@code expenses} table.
 */
@Entity
@Table(name = "expenses")
public class ExpenseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "workspace_id", nullable = false, updatable = false)
    private UUID workspaceId;

    @Column(name = "submitter_id", nullable = false, updatable = false)
    private UUID submitterId;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "merchant", nullable = false, length = 150)
    private String merchant;

    @Column(name = "category", nullable = false, length = 50)
    private String category;

    @Column(name = "amount", nullable = false, precision = 19, scale = 4)
    private BigDecimal amount;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", length = 3, nullable = false, updatable = false)
    private String currencyCode;

    @Column(name = "expense_date", nullable = false)
    private LocalDate expenseDate;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private ExpenseStatus status;

    @Column(name = "revision", nullable = false)
    private int revision;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ExpenseEntity() {
    }

    public ExpenseEntity(
            UUID workspaceId,
            UUID submitterId,
            String title,
            String merchant,
            String category,
            BigDecimal amount,
            String currencyCode,
            LocalDate expenseDate,
            String description
    ) {
        this.workspaceId = workspaceId;
        this.submitterId = submitterId;
        this.title = title;
        this.merchant = merchant;
        this.category = category;
        this.amount = amount;
        this.currencyCode = currencyCode;
        this.expenseDate = expenseDate;
        this.description = description;
        this.status = ExpenseStatus.DRAFT;
        this.revision = 1;
    }

    @PrePersist
    void prePersist() {
        Instant now = Instant.now();
        if (this.status == null) {
            this.status = ExpenseStatus.DRAFT;
        }
        if (this.revision <= 0) {
            this.revision = 1;
        }
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        if (this.updatedAt == null) {
            this.updatedAt = now;
        }
    }

    @PreUpdate
    void preUpdate() {
        this.updatedAt = Instant.now();
    }

    public void updateDetails(
            String title,
            String merchant,
            String category,
            BigDecimal amount,
            LocalDate expenseDate,
            String description
    ) {
        this.title = title;
        this.merchant = merchant;
        this.category = category;
        this.amount = amount;
        this.expenseDate = expenseDate;
        this.description = description;
        this.updatedAt = Instant.now();
    }

    void assignStatus(ExpenseStatus status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getWorkspaceId() {
        return workspaceId;
    }

    public UUID getSubmitterId() {
        return submitterId;
    }

    public String getTitle() {
        return title;
    }

    public String getMerchant() {
        return merchant;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public LocalDate getExpenseDate() {
        return expenseDate;
    }

    public String getDescription() {
        return description;
    }

    public ExpenseStatus getStatus() {
        return status;
    }

    public int getRevision() {
        return revision;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
