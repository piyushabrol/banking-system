
package com.banking.banking_system.service;

import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.exception.AccountNotFoundException;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.exception.InvalidTransactionException;
import com.banking.banking_system.logging.StructuredLogger;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Service
public class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    private final TransactionAuditService transactionAuditService;

    public AccountService(
            AccountRepository accountRepository,
            TransactionRepository transactionRepository,
            TransactionAuditService transactionAuditService) {

        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
        this.transactionAuditService = transactionAuditService;
    }

    public Account createAccount(Account account) {
        return accountRepository.save(account);
    }

    public List<Account> getAllAccounts() {
        return accountRepository.findAll();
    }

    public List<Account> getAccountsByCustomerId(Long customerId) {
        return accountRepository.findByCustomerId(customerId);
    }

    @Transactional(rollbackFor = Exception.class)
    public Account updateAccountStatus(String accountNumber, String status) {
        if (status == null || (!"ACTIVE".equalsIgnoreCase(status) && !"INACTIVE".equalsIgnoreCase(status))) {
            throw new InvalidTransactionException("Account status must be ACTIVE or INACTIVE");
        }
        Account account = accountRepository
                .findByAccountNumberForUpdate(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException("Account not found"));
        account.setStatus(status.toUpperCase());
        return accountRepository.save(account);
    }

    @Transactional(rollbackFor = Exception.class)
    public Account depositMoney(String accountNumber, BigDecimal amount) {
        long startTime = System.nanoTime();
        String transactionId = null;

        StructuredLogger.event(log)
                .operation("DEPOSIT")
                .account(accountNumber)
                .debug("Deposit operation started for account " + accountNumber + " with amount " + amount);

        try {
            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                long durationMs = StructuredLogger.elapsedMillis(startTime);
                StructuredLogger.event(log)
                        .operation("DEPOSIT")
                        .account(accountNumber)
                        .result("REJECTED")
                        .durationMs(durationMs)
                        .errorCategory("VALIDATION_ERROR")
                        .warn("Deposit rejected: Deposit amount must be greater than zero");

                throw new InvalidTransactionException("Deposit amount must be greater than zero");
            }

            Account account = accountRepository
                    .findByAccountNumberForUpdate(accountNumber)
                    .orElseThrow(() -> {
                        long durationMs = StructuredLogger.elapsedMillis(startTime);
                        StructuredLogger.event(log)
                                .operation("DEPOSIT")
                                .account(accountNumber)
                                .result("FAILED")
                                .durationMs(durationMs)
                                .errorCategory("ACCOUNT_NOT_FOUND")
                                .warn("Deposit failed: Account not found for " + accountNumber);
                        return new AccountNotFoundException("Account not found");
                    });

            if (!"ACTIVE".equals(account.getStatus())) {
                long durationMs = StructuredLogger.elapsedMillis(startTime);
                StructuredLogger.event(log)
                        .operation("DEPOSIT")
                        .account(accountNumber)
                        .result("FAILED")
                        .durationMs(durationMs)
                        .errorCategory("ACCOUNT_INACTIVE")
                        .warn("Deposit failed: Cannot deposit into an inactive account " + accountNumber);

                throw new InvalidTransactionException("Cannot deposit into an inactive account");
            }

            account.setBalance(account.getBalance().add(amount));
            accountRepository.save(account);

            Transaction transaction = new Transaction();
            transactionId = UUID.randomUUID().toString();

            transaction.setTransactionId(transactionId);
            transaction.setDestinationAccount(account);
            transaction.setAmount(amount);
            transaction.setType("DEPOSIT");
            transaction.setStatus("SUCCESS");

            transactionRepository.save(transaction);
            transactionAuditService.recordSuccess(
                    transactionId,
                    "DEPOSIT",
                    "Deposit of " + amount + " completed successfully");

            long durationMs = StructuredLogger.elapsedMillis(startTime);
            StructuredLogger.event(log)
                    .transactionId(transactionId)
                    .operation("DEPOSIT")
                    .account(accountNumber)
                    .result("SUCCESS")
                    .durationMs(durationMs)
                    .info("Deposit completed successfully for account " + accountNumber);

            return account;
        } catch (RuntimeException ex) {
            long durationMs = StructuredLogger.elapsedMillis(startTime);
            String errorCategory = resolveAccountErrorCategory(ex);

            StructuredLogger.event(log)
                    .transactionId(transactionId)
                    .operation("DEPOSIT")
                    .account(accountNumber)
                    .result("FAILED")
                    .durationMs(durationMs)
                    .errorCategory(errorCategory)
                    .exception(ex)
                    .warn("Deposit operation failed: " + ex.getMessage());

            recordFailureSafely(transactionId, "DEPOSIT", errorCategory, null, accountNumber, ex,
                    "Deposit failed due to an internal processing error");
            throw ex;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Account withdrawMoney(String accountNumber, BigDecimal amount) {
        long startTime = System.nanoTime();
        String transactionId = null;

        StructuredLogger.event(log)
                .operation("WITHDRAWAL")
                .account(accountNumber)
                .debug("Withdrawal operation started for account " + accountNumber + " with amount " + amount);

        try {
            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                long durationMs = StructuredLogger.elapsedMillis(startTime);
                StructuredLogger.event(log)
                        .operation("WITHDRAWAL")
                        .account(accountNumber)
                        .result("REJECTED")
                        .durationMs(durationMs)
                        .errorCategory("VALIDATION_ERROR")
                        .warn("Withdrawal rejected: Withdrawal amount must be greater than zero");

                throw new InvalidTransactionException("Withdrawal amount must be greater than zero");
            }

            Account account = accountRepository
                    .findByAccountNumberForUpdate(accountNumber)
                    .orElseThrow(() -> {
                        long durationMs = StructuredLogger.elapsedMillis(startTime);
                        StructuredLogger.event(log)
                                .operation("WITHDRAWAL")
                                .account(accountNumber)
                                .result("FAILED")
                                .durationMs(durationMs)
                                .errorCategory("ACCOUNT_NOT_FOUND")
                                .warn("Withdrawal failed: Account not found for " + accountNumber);
                        return new AccountNotFoundException("Account not found");
                    });

            if (!"ACTIVE".equals(account.getStatus())) {
                long durationMs = StructuredLogger.elapsedMillis(startTime);
                StructuredLogger.event(log)
                        .operation("WITHDRAWAL")
                        .account(accountNumber)
                        .result("FAILED")
                        .durationMs(durationMs)
                        .errorCategory("ACCOUNT_INACTIVE")
                        .warn("Withdrawal failed: Cannot withdraw from an inactive account " + accountNumber);

                throw new InvalidTransactionException("Cannot withdraw from an inactive account");
            }

            if (account.getBalance().compareTo(amount) < 0) {
                long durationMs = StructuredLogger.elapsedMillis(startTime);
                StructuredLogger.event(log)
                        .operation("WITHDRAWAL")
                        .account(accountNumber)
                        .result("FAILED")
                        .durationMs(durationMs)
                        .errorCategory("INSUFFICIENT_BALANCE")
                        .warn("Withdrawal failed: Insufficient balance on account " + accountNumber);

                throw new InsufficientBalanceException("Insufficient balance");
            }

            account.setBalance(account.getBalance().subtract(amount));
            accountRepository.save(account);

            Transaction transaction = new Transaction();
            transactionId = UUID.randomUUID().toString();

            transaction.setTransactionId(transactionId);
            transaction.setSourceAccount(account);
            transaction.setAmount(amount);
            transaction.setType("WITHDRAWAL");
            transaction.setStatus("SUCCESS");

            transactionRepository.save(transaction);
            transactionAuditService.recordSuccess(
                    transactionId,
                    "WITHDRAWAL",
                    "Withdrawal of " + amount + " completed successfully");

            long durationMs = StructuredLogger.elapsedMillis(startTime);
            StructuredLogger.event(log)
                    .transactionId(transactionId)
                    .operation("WITHDRAWAL")
                    .account(accountNumber)
                    .result("SUCCESS")
                    .durationMs(durationMs)
                    .info("Withdrawal completed successfully for account " + accountNumber);

            return account;
        } catch (RuntimeException ex) {
            long durationMs = StructuredLogger.elapsedMillis(startTime);
            String errorCategory = resolveAccountErrorCategory(ex);

            StructuredLogger.event(log)
                    .transactionId(transactionId)
                    .operation("WITHDRAWAL")
                    .account(accountNumber)
                    .result("FAILED")
                    .durationMs(durationMs)
                    .errorCategory(errorCategory)
                    .exception(ex)
                    .warn("Withdrawal operation failed: " + ex.getMessage());

            recordFailureSafely(transactionId, "WITHDRAWAL", errorCategory, accountNumber, null, ex,
                    "Withdrawal failed due to an internal processing error");
            throw ex;
        }
    }

    private String resolveAccountErrorCategory(RuntimeException ex) {
        if (ex instanceof InsufficientBalanceException) {
            return "INSUFFICIENT_BALANCE";
        }
        if (ex instanceof AccountNotFoundException) {
            return "ACCOUNT_NOT_FOUND";
        }
        if (ex instanceof InvalidTransactionException) {
            if (ex.getMessage() != null && ex.getMessage().toLowerCase().contains("inactive")) {
                return "ACCOUNT_INACTIVE";
            }
            return "VALIDATION_ERROR";
        }
        if (ex.getMessage() != null) {
            String msg = ex.getMessage().toLowerCase();
            if (msg.contains("not found")) {
                return "ACCOUNT_NOT_FOUND";
            }
            if (msg.contains("inactive")) {
                return "ACCOUNT_INACTIVE";
            }
            if (msg.contains("greater than zero")) {
                return "VALIDATION_ERROR";
            }
        }
        return "PROCESSING_ERROR";
    }

    private void recordFailureSafely(
            String transactionId,
            String action,
            String errorCategory,
            String sourceAccountNumber,
            String destinationAccountNumber,
            RuntimeException ex,
            String fallbackMessage) {
        try {
            String reason = transactionAuditService.resolveFailureReason(ex, fallbackMessage);
            transactionAuditService.recordFailure(
                    transactionId,
                    action,
                    errorCategory,
                    reason,
                    sourceAccountNumber,
                    destinationAccountNumber);
        } catch (RuntimeException auditEx) {
            log.error("Failed to persist {} failure audit record: {}", action, auditEx.getMessage());
        }
    }

}
