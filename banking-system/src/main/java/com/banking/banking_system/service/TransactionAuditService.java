package com.banking.banking_system.service;

import com.banking.banking_system.entity.FailedTransaction;
import com.banking.banking_system.entity.TransactionAudit;
import com.banking.banking_system.exception.AccountNotFoundException;
import com.banking.banking_system.exception.DuplicateTransactionException;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.exception.InvalidTransactionException;
import com.banking.banking_system.repository.FailedTransactionRepository;
import com.banking.banking_system.repository.TransactionAuditRepository;
import com.banking.banking_system.repository.TransactionRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class TransactionAuditService {

    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_FAILED = "FAILED";

    private static final int MAX_TRANSACTION_ID_LENGTH = 100;
    private static final int MAX_ACCOUNT_NUMBER_LENGTH = 20;
    private static final int MAX_ERROR_CATEGORY_LENGTH = 50;
    private static final int MAX_REASON_LENGTH = 500;
    private static final String DEFAULT_ERROR_CATEGORY = "PROCESSING_ERROR";

    private final TransactionAuditRepository transactionAuditRepository;
    private final FailedTransactionRepository failedTransactionRepository;
    private final TransactionRepository transactionRepository;

    public TransactionAuditService(
            TransactionAuditRepository transactionAuditRepository,
            FailedTransactionRepository failedTransactionRepository,
            TransactionRepository transactionRepository) {
        this.transactionAuditRepository = transactionAuditRepository;
        this.failedTransactionRepository = failedTransactionRepository;
        this.transactionRepository = transactionRepository;
    }

    /**
     * Records a successful transaction audit within the caller's active transaction
     * so account/transaction updates and audit logs commit or roll back atomically.
     */
    @Transactional(propagation = Propagation.REQUIRED, rollbackFor = Exception.class)
    public TransactionAudit recordSuccess(String transactionId, String action, String reason) {
        return saveAudit(transactionId, action, STATUS_SUCCESS, reason, "Transaction completed successfully");
    }

    /**
     * Records a failed transaction audit and failure investigation record in an independent
     * transaction so both entries persist even when the main transaction rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public TransactionAudit recordFailure(String transactionId, String action, String reason) {
        return recordFailure(transactionId, action, DEFAULT_ERROR_CATEGORY, reason);
    }

    /**
     * Records a failed transaction audit and categorized failure investigation record in an
     * independent transaction so both entries persist even when the main transaction rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public TransactionAudit recordFailure(String transactionId, String action, String errorCategory, String reason) {
        return recordFailure(transactionId, action, errorCategory, reason, null, null);
    }

    /**
     * Records a failed transaction audit and categorized failure investigation record (including
     * source/destination account context) in an independent transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public TransactionAudit recordFailure(
            String transactionId,
            String action,
            String errorCategory,
            String reason,
            String sourceAccountNumber,
            String destinationAccountNumber) {
        TransactionAudit audit = saveAudit(transactionId, action, STATUS_FAILED, reason, "Transaction failed");
        saveFailedTransaction(
                transactionId,
                action,
                errorCategory,
                reason,
                "Transaction failed",
                sourceAccountNumber,
                destinationAccountNumber);
        return audit;
    }

    /**
     * Records a failure audit and failure investigation entry in a new transaction only when no
     * committed transaction already exists for the given transaction ID (avoids spurious failure
     * records on concurrent idempotent duplicate races).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailureIfTransactionNotExists(String transactionId, String action, String reason) {
        recordFailureIfTransactionNotExists(transactionId, action, DEFAULT_ERROR_CATEGORY, reason);
    }

    /**
     * Records a categorized failure audit and failure investigation entry in a new transaction only
     * when no committed transaction already exists for the given transaction ID.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailureIfTransactionNotExists(
            String transactionId,
            String action,
            String errorCategory,
            String reason) {
        recordFailureIfTransactionNotExists(transactionId, action, errorCategory, reason, null, null);
    }

    /**
     * Records a categorized failure audit and failure investigation entry (with account context)
     * only when no committed transaction already exists for the given transaction ID.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailureIfTransactionNotExists(
            String transactionId,
            String action,
            String errorCategory,
            String reason,
            String sourceAccountNumber,
            String destinationAccountNumber) {
        String normalizedTxId = normalizeTransactionId(transactionId);
        if (normalizedTxId != null && transactionRepository.findByTransactionId(normalizedTxId).isPresent()) {
            return;
        }
        saveAudit(normalizedTxId, action, STATUS_FAILED, reason, "Transaction failed");
        saveFailedTransaction(
                normalizedTxId,
                action,
                errorCategory,
                reason,
                "Transaction failed",
                sourceAccountNumber,
                destinationAccountNumber);
    }

    /**
     * Extracts a safe, user-facing failure reason without exposing stack traces
     * or internal persistence details.
     */
    public String resolveFailureReason(Throwable exception, String fallbackMessage) {
        if (exception == null) {
            return sanitizeReason(fallbackMessage, "Transaction failed");
        }
        if (exception instanceof InsufficientBalanceException
                || exception instanceof AccountNotFoundException
                || exception instanceof InvalidTransactionException
                || exception instanceof DuplicateTransactionException
                || exception instanceof IllegalArgumentException) {
            return sanitizeReason(exception.getMessage(), fallbackMessage);
        }
        if (exception.getClass() == RuntimeException.class && exception.getCause() == null) {
            return sanitizeReason(exception.getMessage(), fallbackMessage);
        }
        if (exception instanceof DataIntegrityViolationException) {
            return "Transaction failed due to data integrity constraint";
        }
        return sanitizeReason(fallbackMessage, "Transaction failed due to an internal processing error");
    }

    private TransactionAudit saveAudit(
            String transactionId,
            String action,
            String status,
            String reason,
            String fallbackReason) {

        TransactionAudit audit = new TransactionAudit();
        audit.setTransactionId(normalizeTransactionId(transactionId));
        audit.setAction(action);
        audit.setStatus(status);
        audit.setReason(sanitizeReason(reason, fallbackReason));
        audit.setTimestamp(LocalDateTime.now());
        return transactionAuditRepository.save(audit);
    }

    private FailedTransaction saveFailedTransaction(
            String transactionId,
            String action,
            String errorCategory,
            String reason,
            String fallbackReason,
            String sourceAccountNumber,
            String destinationAccountNumber) {

        FailedTransaction failed = new FailedTransaction();
        failed.setTransactionId(normalizeTransactionId(transactionId));
        failed.setAction(action);
        failed.setSourceAccountNumber(normalizeAccountNumber(sourceAccountNumber));
        failed.setDestinationAccountNumber(normalizeAccountNumber(destinationAccountNumber));
        failed.setErrorCategory(normalizeErrorCategory(errorCategory));
        failed.setReason(sanitizeReason(reason, fallbackReason));
        failed.setCreatedAt(LocalDateTime.now());
        return failedTransactionRepository.save(failed);
    }

    private String normalizeAccountNumber(String accountNumber) {
        if (accountNumber == null || accountNumber.isBlank()) {
            return null;
        }
        String trimmed = accountNumber.trim();
        if (trimmed.length() > MAX_ACCOUNT_NUMBER_LENGTH) {
            return trimmed.substring(0, MAX_ACCOUNT_NUMBER_LENGTH);
        }
        return trimmed;
    }

    private String normalizeErrorCategory(String errorCategory) {
        if (errorCategory == null || errorCategory.isBlank()) {
            return DEFAULT_ERROR_CATEGORY;
        }
        String trimmed = errorCategory.trim();
        if (trimmed.length() > MAX_ERROR_CATEGORY_LENGTH) {
            return trimmed.substring(0, MAX_ERROR_CATEGORY_LENGTH);
        }
        return trimmed;
    }

    private String normalizeTransactionId(String transactionId) {
        if (transactionId == null || transactionId.isBlank()) {
            return null;
        }
        String trimmed = transactionId.trim();
        if (trimmed.length() > MAX_TRANSACTION_ID_LENGTH) {
            return trimmed.substring(0, MAX_TRANSACTION_ID_LENGTH);
        }
        return trimmed;
    }

    private String sanitizeReason(String reason, String fallback) {
        String effective = (reason == null || reason.isBlank()) ? fallback : reason;
        if (effective == null || effective.isBlank()) {
            effective = "Transaction processed";
        }
        String cleaned = effective.replace('\r', ' ').replace('\n', ' ').trim();
        if (cleaned.length() > MAX_REASON_LENGTH) {
            return cleaned.substring(0, MAX_REASON_LENGTH);
        }
        return cleaned;
    }
}
