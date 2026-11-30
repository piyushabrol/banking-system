package com.banking.banking_system.service;

import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.exception.InsufficientBalanceException;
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

        // Get all transactions
        public List<Transaction> getAllTransactions() {
                return transactionRepository.findAll();
        }

        // Get transactions of a particular account
        public List<Transaction> getTransactionsByAccountNumber(String accountNumber) {

                // Check whether the account exists
                accountRepository.findByAccountNumber(accountNumber)
                                .orElseThrow(() -> new RuntimeException("Account not found"));

                // Find transactions where account is sender or receiver
                return transactionRepository
                                .findBySourceAccount_AccountNumberOrDestinationAccount_AccountNumberOrderByCreatedAtDesc(
                                                accountNumber,
                                                accountNumber);
        }

        // Transfer money between two accounts
        @Transactional(rollbackFor = Exception.class)
        public Transaction transferMoney(TransferRequest request) {

                String transactionId = request != null ? request.getTransactionId() : null;

                try {
                        if (request == null) {
                                throw new IllegalArgumentException("Transfer request is required");
                        }

                        // 1. Get transfer details
                        String fromAccountNumber = request.getFromAccountNumber();
                        String toAccountNumber = request.getToAccountNumber();
                        BigDecimal amount = request.getAmount();

                        // 2. Validate transaction ID
                        if (transactionId == null || transactionId.isBlank()) {
                                throw new IllegalArgumentException("Transaction ID is required");
                        }

                        // 3. Check whether transaction ID already exists
                        var existingTransaction = transactionRepository
                                        .findByTransactionId(transactionId);

                        if (existingTransaction.isPresent()) {
                                return existingTransaction.get();
                        }

                        if (fromAccountNumber == null || toAccountNumber == null) {
                                throw new IllegalArgumentException("Account numbers are required");
                        }

                        // 4. Validate amount
                        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
                                throw new IllegalArgumentException(
                                                "Transfer amount must be greater than zero");
                        }

                        // 5. Check sender and receiver are different
                        if (fromAccountNumber.equals(toAccountNumber)) {
                                throw new IllegalArgumentException(
                                                "Cannot transfer money to the same account");
                        }

                        // Lock accounts in a consistent order
                        String firstAccountNumber = fromAccountNumber.compareTo(toAccountNumber) < 0
                                        ? fromAccountNumber
                                        : toAccountNumber;

                        String secondAccountNumber = fromAccountNumber.compareTo(toAccountNumber) < 0
                                        ? toAccountNumber
                                        : fromAccountNumber;

                        // Acquire locks in sorted order
                        Account firstAccount = accountRepository
                                        .findByAccountNumberForUpdate(firstAccountNumber)
                                        .orElseThrow(() -> new RuntimeException("Account not found"));

                        Account secondAccount = accountRepository
                                        .findByAccountNumberForUpdate(secondAccountNumber)
                                        .orElseThrow(() -> new RuntimeException("Account not found"));

                        // Identify sender and receiver correctly
                        Account fromAccount = fromAccountNumber.equals(firstAccountNumber)
                                        ? firstAccount
                                        : secondAccount;

                        Account toAccount = toAccountNumber.equals(firstAccountNumber)
                                        ? firstAccount
                                        : secondAccount;
                        // Recheck transaction ID after acquiring account locks
                        var duplicateTransaction = transactionRepository
                                        .findByTransactionIdForUpdate(transactionId);

                        if (duplicateTransaction.isPresent()) {
                                return duplicateTransaction.get();
                        }

                        // 7. Check account status
                        if (!"ACTIVE".equals(fromAccount.getStatus())
                                        || !"ACTIVE".equals(toAccount.getStatus())) {

                                throw new IllegalArgumentException(
                                                "Both accounts must be ACTIVE");
                        }

                        // 8. Check sufficient balance
                        if (fromAccount.getBalance().compareTo(amount) < 0) {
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

                        return savedTransaction;
                } catch (DataIntegrityViolationException ex) {
                        recordTransferFailureSafely(transactionId, ex, true);
                        throw ex;
                } catch (RuntimeException ex) {
                        recordTransferFailureSafely(transactionId, ex, false);
                        throw ex;
                }
        }

        private void recordTransferFailureSafely(
                        String transactionId,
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
                                                reason);
                        } else {
                                transactionAuditService.recordFailure(
                                                transactionId,
                                                "TRANSFER",
                                                reason);
                        }
                } catch (RuntimeException auditEx) {
                        log.error("Failed to persist TRANSFER failure audit record: {}", auditEx.getMessage());
                }
        }
}
