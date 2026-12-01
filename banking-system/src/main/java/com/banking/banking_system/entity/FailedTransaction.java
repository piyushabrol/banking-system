package com.banking.banking_system.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "failed_transaction",
        indexes = {
                @Index(name = "idx_failed_tx_transaction_id", columnList = "transactionId"),
                @Index(name = "idx_failed_tx_error_category", columnList = "errorCategory"),
                @Index(name = "idx_failed_tx_created_at", columnList = "createdAt"),
                @Index(name = "idx_failed_tx_source_acc", columnList = "sourceAccountNumber"),
                @Index(name = "idx_failed_tx_dest_acc", columnList = "destinationAccountNumber")
        }
)
public class FailedTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(length = 100)
    private String transactionId;

    @Column(nullable = false, length = 30)
    private String action;

    @Column(length = 20)
    private String sourceAccountNumber;

    @Column(length = 20)
    private String destinationAccountNumber;

    @Column(nullable = false, length = 50)
    private String errorCategory;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    public FailedTransaction() {
    }

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public void setTransactionId(String transactionId) {
        this.transactionId = transactionId;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getSourceAccountNumber() {
        return sourceAccountNumber;
    }

    public void setSourceAccountNumber(String sourceAccountNumber) {
        this.sourceAccountNumber = sourceAccountNumber;
    }

    public String getDestinationAccountNumber() {
        return destinationAccountNumber;
    }

    public void setDestinationAccountNumber(String destinationAccountNumber) {
        this.destinationAccountNumber = destinationAccountNumber;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
