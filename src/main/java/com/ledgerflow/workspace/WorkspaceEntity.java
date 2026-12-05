package com.ledgerflow.workspace;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA entity mapped to the {@code workspaces} table.
 */
@Entity
@Table(name = "workspaces")
public class WorkspaceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "currency_code", length = 3, nullable = false)
    private String currencyCode;

    @Column(name = "receipt_required_threshold", nullable = false, precision = 19, scale = 4)
    private BigDecimal receiptRequiredThreshold;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected WorkspaceEntity() {
    }

    public WorkspaceEntity(String name, String currencyCode, BigDecimal receiptRequiredThreshold) {
        this.name = name;
        this.currencyCode = currencyCode;
        this.receiptRequiredThreshold = receiptRequiredThreshold;
    }

    @PrePersist
    void prePersist() {
        if (this.currencyCode == null) {
            this.currencyCode = "INR";
        }
        if (this.receiptRequiredThreshold == null) {
            this.receiptRequiredThreshold = new BigDecimal("500.0000");
        }
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void updateName(String name) {
        this.name = name;
    }

    public void updateReceiptRequiredThreshold(BigDecimal receiptRequiredThreshold) {
        this.receiptRequiredThreshold = receiptRequiredThreshold;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getCurrencyCode() {
        return currencyCode;
    }

    public BigDecimal getReceiptRequiredThreshold() {
        return receiptRequiredThreshold;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
