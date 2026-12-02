package com.banking.banking_system.service;

import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.exception.AccountNotFoundException;
import com.banking.banking_system.exception.DuplicateTransactionException;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.exception.InvalidTransactionException;
import com.banking.banking_system.logging.StructuredLogger;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.TransactionRepository;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
public class TransactionService {

        private static final Logger log = LoggerFactory.getLogger(TransactionService.class);

        public Optional<Transaction> getTransactionByTransactionId(String transactionId) {
                return transactionRepository.findByTransactionId(transactionId);
        }

        private final TransactionRepository transactionRepository;
        private final AccountRepository accountRepository;
        private final TransactionAuditService transactionAuditService;

        public TransactionService(
                        TransactionRepository transactionRepository,
                        AccountRepository accountRepository,
                        TransactionAuditService transactionAuditService) {

                this.transactionRepository = transactionRepository;
                this.accountRepository = accountRepository;
                this.transactionAuditService = transactionAuditService;
        }

        // Get recent transactions (capped so large benchmark datasets never overload HTTP responses)
        public List<Transaction> getAllTransactions() {
                return transactionRepository.findAll(
                                org.springframework.data.domain.PageRequest.of(
                                                0,
                                                250,
                                                org.springframework.data.domain.Sort.by(
                                                                org.springframework.data.domain.Sort.Direction.DESC,
                                                                "id")))
                                .getContent();
        }

        // Get transactions of a particular account
        public List<Transaction> getTransactionsByAccountNumber(String accountNumber) {

                // Check whether the account exists
                accountRepository.findByAccountNumber(accountNumber)
                                .orElseThrow(() -> new AccountNotFoundException("Account not found"));

                // Find transactions where account is sender or receiver
                return transactionRepository
                                .findBySourceAccount_AccountNumberOrDestinationAccount_AccountNumberOrderByCreatedAtDesc(
                                                accountNumber,
                                                accountNumber);
        }

        // Transfer money between two accounts
        @Transactional(rollbackFor = Exception.class)
        public Transaction transferMoney(TransferRequest request) {
                long startTime = System.nanoTime();
                String transactionId = request != null ? request.getTransactionId() : null;
                String fromAccountNumber = request != null ? request.getFromAccountNumber() : null;
                String toAccountNumber = request != null ? request.getToAccountNumber() : null;
                BigDecimal amount = request != null ? request.getAmount() : null;

                StructuredLogger.event(log)
                                .transactionId(transactionId)
                                .sourceAccount(fromAccountNumber)
                                .destinationAccount(toAccountNumber)
                                .operation("TRANSFER")
                                .debug("Transfer operation initiated from " + fromAccountNumber + " to "
                                                + toAccountNumber);

                try {
                        if (request == null) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .operation("TRANSFER")
                                                .result("REJECTED")
                                                .durationMs(durationMs)
                                                .errorCategory("VALIDATION_ERROR")
                                                .warn("Transfer rejected: request is null");
                                throw new InvalidTransactionException("Transfer request is required");
                        }

                        // 2. Validate transaction ID
                        if (transactionId == null || transactionId.isBlank()) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("REJECTED")
                                                .durationMs(durationMs)
                                                .errorCategory("VALIDATION_ERROR")
                                                .warn("Transfer rejected: Transaction ID is required");
                                throw new InvalidTransactionException("Transaction ID is required");
                        }


                        if (fromAccountNumber == null || toAccountNumber == null) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("REJECTED")
                                                .durationMs(durationMs)
                                                .errorCategory("VALIDATION_ERROR")
                                                .warn("Transfer rejected: Source and destination account numbers are required");
                                throw new InvalidTransactionException("Account numbers are required");
                        }

                        // 4. Validate amount
                        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("REJECTED")
                                                .durationMs(durationMs)
                                                .errorCategory("VALIDATION_ERROR")
                                                .warn("Transfer rejected: Amount must be greater than zero");
                                throw new InvalidTransactionException(
                                                "Transfer amount must be greater than zero");
                        }

                        // 5. Check sender and receiver are different
                        if (fromAccountNumber.equals(toAccountNumber)) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("REJECTED")
                                                .durationMs(durationMs)
                                                .errorCategory("VALIDATION_ERROR")
                                                .warn("Transfer rejected: Cannot transfer money to the same account");
                                throw new InvalidTransactionException(
                                                "Cannot transfer money to the same account");
                        }

                        // Lock accounts in a consistent order
                        String firstAccountNumber = fromAccountNumber.compareTo(toAccountNumber) < 0
                                        ? fromAccountNumber
                                        : toAccountNumber;

                        String secondAccountNumber = fromAccountNumber.compareTo(toAccountNumber) < 0
                                        ? toAccountNumber
                                        : fromAccountNumber;

                        StructuredLogger.event(log)
                                        .transactionId(transactionId)
                                        .sourceAccount(fromAccountNumber)
                                        .destinationAccount(toAccountNumber)
                                        .operation("TRANSFER")
                                        .debug("Acquiring pessimistic locks in order: " + firstAccountNumber
                                                        + ", then " + secondAccountNumber);

                        // Acquire locks in sorted order
                        Account firstAccount = accountRepository
                                        .findByAccountNumberForUpdate(firstAccountNumber)
                                        .orElseThrow(() -> {
                                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                                StructuredLogger.event(log)
                                                                .transactionId(transactionId)
                                                                .sourceAccount(fromAccountNumber)
                                                                .destinationAccount(toAccountNumber)
                                                                .operation("TRANSFER")
                                                                .result("FAILED")
                                                                .durationMs(durationMs)
                                                                .errorCategory("ACCOUNT_NOT_FOUND")
                                                                .warn("Transfer failed: Account not found for "
                                                                                + firstAccountNumber);
                                                return new AccountNotFoundException("Account not found");
                                        });

                        Account secondAccount = accountRepository
                                        .findByAccountNumberForUpdate(secondAccountNumber)
                                        .orElseThrow(() -> {
                                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                                StructuredLogger.event(log)
                                                                .transactionId(transactionId)
                                                                .sourceAccount(fromAccountNumber)
                                                                .destinationAccount(toAccountNumber)
                                                                .operation("TRANSFER")
                                                                .result("FAILED")
                                                                .durationMs(durationMs)
                                                                .errorCategory("ACCOUNT_NOT_FOUND")
                                                                .warn("Transfer failed: Account not found for "
                                                                                + secondAccountNumber);
                                                return new AccountNotFoundException("Account not found");
                                        });

                        // Identify sender and receiver correctly
                        Account fromAccount = fromAccountNumber.equals(firstAccountNumber)
                                        ? firstAccount
                                        : secondAccount;

                        Account toAccount = toAccountNumber.equals(firstAccountNumber)
                                        ? firstAccount
                                        : secondAccount;

                        // Recheck transaction ID after acquiring account locks (idempotency check)
                        StructuredLogger.event(log)
                                        .transactionId(transactionId)
                                        .sourceAccount(fromAccountNumber)
                                        .destinationAccount(toAccountNumber)
                                        .operation("TRANSFER")
                                        .debug("Rechecking transaction idempotency under lock for "
                                                        + transactionId);

                        var duplicateTransaction = transactionRepository
                                        .findByTransactionId(transactionId);

                        if (duplicateTransaction.isPresent()) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("SUCCESS")
                                                .durationMs(durationMs)
                                                .info("Duplicate transaction detected under lock for "
                                                                + transactionId + "; returning existing transaction");
                                return duplicateTransaction.get();
                        }

                        // 7. Check account status
                        if (!"ACTIVE".equals(fromAccount.getStatus())
                                        || !"ACTIVE".equals(toAccount.getStatus())) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("FAILED")
                                                .durationMs(durationMs)
                                                .errorCategory("ACCOUNT_INACTIVE")
                                                .warn("Transfer failed: Both accounts must be ACTIVE (from="
                                                                + fromAccount.getStatus() + ", to="
                                                                + toAccount.getStatus() + ")");
                                throw new InvalidTransactionException(
                                                "Both accounts must be ACTIVE");
                        }

                        // 8. Check sufficient balance
                        if (fromAccount.getBalance().compareTo(amount) < 0) {
                                long durationMs = StructuredLogger.elapsedMillis(startTime);
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("FAILED")
                                                .durationMs(durationMs)
                                                .errorCategory("INSUFFICIENT_BALANCE")
                                                .warn("Transfer failed: Insufficient balance in source account "
                                                                + fromAccountNumber);
                                throw new InsufficientBalanceException(
                                                "Insufficient balance");
                        }

                        // 9. Deduct money from sender
                        fromAccount.setBalance(
                                        fromAccount.getBalance().subtract(amount));

                        // 10. Add money to receiver
                        toAccount.setBalance(
                                        toAccount.getBalance().add(amount));

                        // 11. Save updated accounts
                        accountRepository.save(fromAccount);
                        accountRepository.save(toAccount);

                        // 12. Create transaction record
                        Transaction transaction = new Transaction();

                        transaction.setTransactionId(transactionId);
                        transaction.setSourceAccount(fromAccount);
                        transaction.setDestinationAccount(toAccount);
                        transaction.setAmount(amount);
                        transaction.setType("TRANSFER");
                        transaction.setStatus("SUCCESS");

                        // 13. Save transaction
                        Transaction savedTransaction = transactionRepository.save(transaction);

                        // 14. Record success audit in the same transaction
                        transactionAuditService.recordSuccess(
                                        transactionId,
                                        "TRANSFER",
                                        "Transfer of " + amount + " completed successfully");

                        long durationMs = StructuredLogger.elapsedMillis(startTime);
                        StructuredLogger.event(log)
                                        .transactionId(transactionId)
                                        .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                        .sourceAccount(fromAccountNumber)
                                        .destinationAccount(toAccountNumber)
                                        .operation("TRANSFER")
                                        .result("SUCCESS")
                                        .durationMs(durationMs)
                                        .info("Transfer completed successfully for transaction "
                                                        + transactionId);

                        return savedTransaction;
                } catch (DataIntegrityViolationException ex) {
                        long durationMs = StructuredLogger.elapsedMillis(startTime);
                        StructuredLogger.event(log)
                                        .transactionId(transactionId)
                                        .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                        .sourceAccount(fromAccountNumber)
                                        .destinationAccount(toAccountNumber)
                                        .operation("TRANSFER")
                                        .result("FAILED")
                                        .durationMs(durationMs)
                                        .errorCategory("DATA_INTEGRITY_VIOLATION")
                                        .exception(ex)
                                        .warn("Transfer failed due to data integrity violation; triggering transaction rollback: "
                                                        + ex.getMessage());

                        recordTransferFailureSafely(transactionId, "DATA_INTEGRITY_VIOLATION",
                                        fromAccountNumber, toAccountNumber, ex, true);
                        throw ex;
                } catch (RuntimeException ex) {
                        long durationMs = StructuredLogger.elapsedMillis(startTime);
                        String category = resolveTransferErrorCategory(ex);

                        if (ex instanceof InsufficientBalanceException
                                        || ex instanceof AccountNotFoundException
                                        || ex instanceof InvalidTransactionException
                                        || ex instanceof DuplicateTransactionException
                                        || ex instanceof IllegalArgumentException
                                        || ex instanceof org.springframework.dao.CannotAcquireLockException
                                        || (ex.getMessage() != null && (ex.getMessage().contains("Account not found")
                                                        || ex.getMessage().toLowerCase().contains("deadlock")))) {
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("FAILED")
                                                .durationMs(durationMs)
                                                .errorCategory(category)
                                                .exception(ex)
                                                .warn("Transfer failed; rolling back transaction: " + ex.getMessage());
                        } else {
                                StructuredLogger.event(log)
                                                .transactionId(transactionId)
                                                .account(formatAccountPair(fromAccountNumber, toAccountNumber))
                                                .sourceAccount(fromAccountNumber)
                                                .destinationAccount(toAccountNumber)
                                                .operation("TRANSFER")
                                                .result("FAILED")
                                                .durationMs(durationMs)
                                                .errorCategory(category)
                                                .exception(ex)
                                                .error("Unexpected exception during transfer; rolling back transaction: "
                                                                + ex.getMessage(), ex);
                        }

                        recordTransferFailureSafely(transactionId, category,
                                        fromAccountNumber, toAccountNumber, ex, false);
                        throw ex;
                }
        }

        private String formatAccountPair(String fromAccountNumber, String toAccountNumber) {
                if (fromAccountNumber != null && toAccountNumber != null) {
                        return fromAccountNumber + "->" + toAccountNumber;
                }
                return fromAccountNumber != null ? fromAccountNumber : toAccountNumber;
        }

        private String resolveTransferErrorCategory(RuntimeException ex) {
                if (ex instanceof InsufficientBalanceException) {
                        return "INSUFFICIENT_BALANCE";
                }
                if (ex instanceof AccountNotFoundException) {
                        return "ACCOUNT_NOT_FOUND";
                }
                if (ex instanceof DuplicateTransactionException) {
                        return "DUPLICATE_TRANSACTION";
                }
                if (ex instanceof InvalidTransactionException) {
                        if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("active")) {
                                return "ACCOUNT_INACTIVE";
                        }
                        return "VALIDATION_ERROR";
                }
                if (ex instanceof IllegalArgumentException) {
                        return "VALIDATION_ERROR";
                }
                if (ex instanceof org.springframework.dao.CannotAcquireLockException
                                || (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("deadlock"))) {
                        return "LOCK_CONTENTION";
                }
                if (ex.getMessage() != null) {
                        String msg = ex.getMessage().toLowerCase();
                        if (msg.contains("not found")) {
                                return "ACCOUNT_NOT_FOUND";
                        }
                        if (msg.contains("active")) {
                                return "ACCOUNT_INACTIVE";
                        }
                }
                return "UNEXPECTED_ERROR";
        }

        private void recordTransferFailureSafely(
                        String transactionId,
                        String errorCategory,
                        String sourceAccountNumber,
                        String destinationAccountNumber,
                        RuntimeException ex,
                        boolean checkDuplicateBeforeAudit) {
                try {
                        String reason = transactionAuditService.resolveFailureReason(
                                        ex,
                                        "Transfer failed due to an internal processing error");
                        if (checkDuplicateBeforeAudit) {
                                transactionAuditService.recordFailureIfTransactionNotExists(
                                                transactionId,
                                                "TRANSFER",
                                                errorCategory,
                                                reason,
                                                sourceAccountNumber,
                                                destinationAccountNumber);
                        } else {
                                transactionAuditService.recordFailure(
                                                transactionId,
                                                "TRANSFER",
                                                errorCategory,
                                                reason,
                                                sourceAccountNumber,
                                                destinationAccountNumber);
                        }
                } catch (RuntimeException auditEx) {
                        log.error("Failed to persist TRANSFER failure audit record: {}", auditEx.getMessage());
                }
        }
}
