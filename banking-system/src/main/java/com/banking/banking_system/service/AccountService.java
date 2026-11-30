
package com.banking.banking_system.service;

import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.TransactionRepository;
import com.banking.banking_system.exception.InsufficientBalanceException;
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

    @Transactional(rollbackFor = Exception.class)
    public Account depositMoney(String accountNumber, BigDecimal amount) {
        String transactionId = null;
        try {
            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new RuntimeException(
                        "Deposit amount must be greater than zero");
            }

            Account account = accountRepository
                    .findByAccountNumberForUpdate(accountNumber)
                    .orElseThrow(() -> new RuntimeException("Account not found"));

            if (!"ACTIVE".equals(account.getStatus())) {
                throw new RuntimeException(
                        "Cannot deposit into an inactive account");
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

            return account;
        } catch (RuntimeException ex) {
            recordFailureSafely(transactionId, "DEPOSIT", ex, "Deposit failed due to an internal processing error");
            throw ex;
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public Account withdrawMoney(String accountNumber, BigDecimal amount) {
        String transactionId = null;
        try {
            if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                throw new RuntimeException(
                        "Withdrawal amount must be greater than zero");
            }

            Account account = accountRepository
                    .findByAccountNumberForUpdate(accountNumber)
                    .orElseThrow(() -> new RuntimeException("Account not found"));

            if (!"ACTIVE".equals(account.getStatus())) {
                throw new RuntimeException(
                        "Cannot withdraw from an inactive account");
            }

            if (account.getBalance().compareTo(amount) < 0) {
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

            return account;
        } catch (RuntimeException ex) {
            recordFailureSafely(transactionId, "WITHDRAWAL", ex, "Withdrawal failed due to an internal processing error");
            throw ex;
        }
    }

    private void recordFailureSafely(
            String transactionId,
            String action,
            RuntimeException ex,
            String fallbackMessage) {
        try {
            String reason = transactionAuditService.resolveFailureReason(ex, fallbackMessage);
            transactionAuditService.recordFailure(transactionId, action, reason);
        } catch (RuntimeException auditEx) {
            log.error("Failed to persist {} failure audit record: {}", action, auditEx.getMessage());
        }
    }

}
