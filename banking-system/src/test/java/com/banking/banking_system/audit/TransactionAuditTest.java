package com.banking.banking_system.audit;

import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.entity.FailedTransaction;
import com.banking.banking_system.entity.Transaction;
import com.banking.banking_system.entity.TransactionAudit;
import com.banking.banking_system.exception.AccountNotFoundException;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.exception.InvalidTransactionException;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.repository.FailedTransactionRepository;
import com.banking.banking_system.repository.TransactionAuditRepository;
import com.banking.banking_system.repository.TransactionRepository;
import com.banking.banking_system.service.AccountService;
import com.banking.banking_system.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class TransactionAuditTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private TransactionAuditRepository transactionAuditRepository;

    @Autowired
    private FailedTransactionRepository failedTransactionRepository;

    private Customer createCustomer(String suffix) {
        Customer customer = new Customer();
        customer.setName("Audit User " + suffix);
        customer.setEmail("audit_" + suffix + "@example.com");
        return customerRepository.save(customer);
    }

    private Account createAccount(Customer customer, String accountNumber, String balance, String status) {
        Account account = new Account();
        account.setAccountNumber(accountNumber);
        account.setBalance(new BigDecimal(balance));
        account.setStatus(status);
        account.setCustomer(customer);
        return accountRepository.save(account);
    }

    @Test
    void successfulDepositCreatesSuccessAuditRecord() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("dep_" + suffix);
        String accountNumber = "DEP_" + suffix;
        createAccount(customer, accountNumber, "1000.00", "ACTIVE");

        Account updated = accountService.depositMoney(accountNumber, new BigDecimal("500.00"));
        assertEquals(0, updated.getBalance().compareTo(new BigDecimal("1500.00")));

        List<Transaction> transactions = transactionRepository
                .findBySourceAccount_AccountNumberOrDestinationAccount_AccountNumberOrderByCreatedAtDesc(
                        accountNumber, accountNumber);
        assertEquals(1, transactions.size());
        String txId = transactions.get(0).getTransactionId();

        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(txId);
        assertEquals(1, audits.size());
        TransactionAudit audit = audits.get(0);
        assertEquals("DEPOSIT", audit.getAction());
        assertEquals("SUCCESS", audit.getStatus());
        assertNotNull(audit.getReason());
        assertFalse(audit.getReason().isBlank());
        assertNotNull(audit.getTimestamp());
    }

    @Test
    void successfulWithdrawalCreatesSuccessAuditRecord() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("wd_" + suffix);
        String accountNumber = "WD_" + suffix;
        createAccount(customer, accountNumber, "1000.00", "ACTIVE");

        Account updated = accountService.withdrawMoney(accountNumber, new BigDecimal("400.00"));
        assertEquals(0, updated.getBalance().compareTo(new BigDecimal("600.00")));

        List<Transaction> transactions = transactionRepository
                .findBySourceAccount_AccountNumberOrDestinationAccount_AccountNumberOrderByCreatedAtDesc(
                        accountNumber, accountNumber);
        assertEquals(1, transactions.size());
        String txId = transactions.get(0).getTransactionId();

        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(txId);
        assertEquals(1, audits.size());
        TransactionAudit audit = audits.get(0);
        assertEquals("WITHDRAWAL", audit.getAction());
        assertEquals("SUCCESS", audit.getStatus());
        assertNotNull(audit.getReason());
        assertFalse(audit.getReason().isBlank());
        assertNotNull(audit.getTimestamp());
    }

    @Test
    void successfulTransferCreatesSuccessAuditRecord() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("tr_" + suffix);
        String fromAcc = "TRF1_" + suffix;
        String toAcc = "TRF2_" + suffix;
        createAccount(customer, fromAcc, "1000.00", "ACTIVE");
        createAccount(customer, toAcc, "500.00", "ACTIVE");

        String txId = "AUDIT_TXN_SUCC_" + suffix;
        TransferRequest request = new TransferRequest();
        request.setTransactionId(txId);
        request.setFromAccountNumber(fromAcc);
        request.setToAccountNumber(toAcc);
        request.setAmount(new BigDecimal("250.00"));

        Transaction tx = transactionService.transferMoney(request);
        assertEquals("SUCCESS", tx.getStatus());

        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(txId);
        assertEquals(1, audits.size());
        TransactionAudit audit = audits.get(0);
        assertEquals(txId, audit.getTransactionId());
        assertEquals("TRANSFER", audit.getAction());
        assertEquals("SUCCESS", audit.getStatus());
        assertNotNull(audit.getReason());
        assertFalse(audit.getReason().isBlank());
        assertNotNull(audit.getTimestamp());
    }

    @Test
    void insufficientBalanceCreatesFailedAuditRecord() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("insuff_" + suffix);
        String fromAcc = "INS1_" + suffix;
        String toAcc = "INS2_" + suffix;
        createAccount(customer, fromAcc, "100.00", "ACTIVE");
        createAccount(customer, toAcc, "500.00", "ACTIVE");

        String txId = "AUDIT_TXN_INSUFF_" + suffix;
        TransferRequest request = new TransferRequest();
        request.setTransactionId(txId);
        request.setFromAccountNumber(fromAcc);
        request.setToAccountNumber(toAcc);
        request.setAmount(new BigDecimal("250.00"));

        assertThrows(InsufficientBalanceException.class, () -> transactionService.transferMoney(request));

        assertTrue(transactionRepository.findByTransactionId(txId).isEmpty());
        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(txId);
        assertEquals(1, audits.size());
        TransactionAudit transferAudit = audits.get(0);
        assertEquals("TRANSFER", transferAudit.getAction());
        assertEquals("FAILED", transferAudit.getStatus());
        assertEquals("Insufficient balance", transferAudit.getReason());
        assertNotNull(transferAudit.getTimestamp());

        List<FailedTransaction> failedTransfers = failedTransactionRepository.findByTransactionId(txId);
        assertEquals(1, failedTransfers.size());
        assertEquals("TRANSFER", failedTransfers.get(0).getAction());
        assertEquals("INSUFFICIENT_BALANCE", failedTransfers.get(0).getErrorCategory());
        assertEquals("Insufficient balance", failedTransfers.get(0).getReason());
        assertNotNull(failedTransfers.get(0).getCreatedAt());

        int failedWithdrawalsBefore = transactionAuditRepository
                .findByActionAndStatus("WITHDRAWAL", "FAILED").size();
        assertThrows(InsufficientBalanceException.class,
                () -> accountService.withdrawMoney(fromAcc, new BigDecimal("500.00")));
        List<TransactionAudit> failedWithdrawalsAfter = transactionAuditRepository
                .findByActionAndStatus("WITHDRAWAL", "FAILED");
        assertEquals(failedWithdrawalsBefore + 1, failedWithdrawalsAfter.size());
        TransactionAudit latestWithdrawalFailure = failedWithdrawalsAfter.get(failedWithdrawalsAfter.size() - 1);
        assertEquals("Insufficient balance", latestWithdrawalFailure.getReason());
        assertNotNull(latestWithdrawalFailure.getTimestamp());
    }

    @Test
    void missingOrInactiveOrInvalidAccountCreatesFailedAuditRecord() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("inv_" + suffix);
        String activeAcc = "ACT_" + suffix;
        String inactiveAcc = "INACT_" + suffix;
        createAccount(customer, activeAcc, "500.00", "ACTIVE");
        createAccount(customer, inactiveAcc, "500.00", "INACTIVE");

        // Missing account on transfer
        String missingTxId = "AUDIT_TXN_MISS_" + suffix;
        TransferRequest missingReq = new TransferRequest();
        missingReq.setTransactionId(missingTxId);
        missingReq.setFromAccountNumber(activeAcc);
        missingReq.setToAccountNumber("NO_SUCH_" + suffix);
        missingReq.setAmount(new BigDecimal("50.00"));

        assertThrows(AccountNotFoundException.class, () -> transactionService.transferMoney(missingReq));
        List<TransactionAudit> missingAudits = transactionAuditRepository.findByTransactionId(missingTxId);
        assertEquals(1, missingAudits.size());
        assertEquals("TRANSFER", missingAudits.get(0).getAction());
        assertEquals("FAILED", missingAudits.get(0).getStatus());
        assertEquals("Account not found", missingAudits.get(0).getReason());
        List<FailedTransaction> missingFailed = failedTransactionRepository.findByTransactionId(missingTxId);
        assertEquals(1, missingFailed.size());
        assertEquals("ACCOUNT_NOT_FOUND", missingFailed.get(0).getErrorCategory());

        // Inactive account on transfer
        String inactiveTxId = "AUDIT_TXN_INACT_" + suffix;
        TransferRequest inactiveReq = new TransferRequest();
        inactiveReq.setTransactionId(inactiveTxId);
        inactiveReq.setFromAccountNumber(activeAcc);
        inactiveReq.setToAccountNumber(inactiveAcc);
        inactiveReq.setAmount(new BigDecimal("50.00"));

        assertThrows(InvalidTransactionException.class, () -> transactionService.transferMoney(inactiveReq));
        List<TransactionAudit> inactiveAudits = transactionAuditRepository.findByTransactionId(inactiveTxId);
        assertEquals(1, inactiveAudits.size());
        assertEquals("TRANSFER", inactiveAudits.get(0).getAction());
        assertEquals("FAILED", inactiveAudits.get(0).getStatus());
        assertEquals("Both accounts must be ACTIVE", inactiveAudits.get(0).getReason());
        List<FailedTransaction> inactiveFailed = failedTransactionRepository.findByTransactionId(inactiveTxId);
        assertEquals(1, inactiveFailed.size());
        assertEquals("ACCOUNT_INACTIVE", inactiveFailed.get(0).getErrorCategory());

        // Invalid amount on transfer
        String badAmtTxId = "AUDIT_TXN_AMT_" + suffix;
        TransferRequest badAmtReq = new TransferRequest();
        badAmtReq.setTransactionId(badAmtTxId);
        badAmtReq.setFromAccountNumber(activeAcc);
        badAmtReq.setToAccountNumber(inactiveAcc);
        badAmtReq.setAmount(new BigDecimal("-10.00"));

        assertThrows(InvalidTransactionException.class, () -> transactionService.transferMoney(badAmtReq));
        List<TransactionAudit> badAmtAudits = transactionAuditRepository.findByTransactionId(badAmtTxId);
        assertEquals(1, badAmtAudits.size());
        assertEquals("FAILED", badAmtAudits.get(0).getStatus());
        assertEquals("Transfer amount must be greater than zero", badAmtAudits.get(0).getReason());
        List<FailedTransaction> badAmtFailed = failedTransactionRepository.findByTransactionId(badAmtTxId);
        assertEquals(1, badAmtFailed.size());
        assertEquals("VALIDATION_ERROR", badAmtFailed.get(0).getErrorCategory());

        // Missing account on deposit
        int failedDepositsBefore = transactionAuditRepository
                .findByActionAndStatus("DEPOSIT", "FAILED").size();
        assertThrows(AccountNotFoundException.class,
                () -> accountService.depositMoney("NO_SUCH_" + suffix, new BigDecimal("100.00")));
        List<TransactionAudit> failedDepositsAfter = transactionAuditRepository
                .findByActionAndStatus("DEPOSIT", "FAILED");
        assertEquals(failedDepositsBefore + 1, failedDepositsAfter.size());

        // Invalid amount and inactive account on deposit/withdrawal
        assertThrows(InvalidTransactionException.class,
                () -> accountService.depositMoney(activeAcc, BigDecimal.ZERO));
        assertThrows(InvalidTransactionException.class,
                () -> accountService.depositMoney(inactiveAcc, new BigDecimal("50.00")));
        assertThrows(AccountNotFoundException.class,
                () -> accountService.withdrawMoney("NO_SUCH_" + suffix, new BigDecimal("50.00")));
        assertThrows(InvalidTransactionException.class,
                () -> accountService.withdrawMoney(inactiveAcc, new BigDecimal("50.00")));
    }

    @Test
    void failedTransferRollsBackBothBalancesAndPreservesFailureAuditAfterRollback() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("rb_" + suffix);
        String fromAcc = "RB1_" + suffix;
        String toAcc = "RB2_" + suffix;
        createAccount(customer, fromAcc, "1000.00", "ACTIVE");
        createAccount(customer, toAcc, "500.00", "ACTIVE");

        // Exceeds transactions.transaction_id column length (50), failing AFTER both accounts are updated/saved
        String overlongTxId = "AUDIT_TXN_RB_" + suffix + "_" + "X".repeat(45);
        TransferRequest request = new TransferRequest();
        request.setTransactionId(overlongTxId);
        request.setFromAccountNumber(fromAcc);
        request.setToAccountNumber(toAcc);
        request.setAmount(new BigDecimal("200.00"));

        assertThrows(DataIntegrityViolationException.class, () -> transactionService.transferMoney(request));

        Account reloadedFrom = accountRepository.findByAccountNumber(fromAcc).orElseThrow();
        Account reloadedTo = accountRepository.findByAccountNumber(toAcc).orElseThrow();
        assertEquals(0, reloadedFrom.getBalance().compareTo(new BigDecimal("1000.00")));
        assertEquals(0, reloadedTo.getBalance().compareTo(new BigDecimal("500.00")));

        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(overlongTxId);
        assertEquals(1, audits.size());
        TransactionAudit audit = audits.get(0);
        assertEquals("TRANSFER", audit.getAction());
        assertEquals("FAILED", audit.getStatus());
        assertNotNull(audit.getReason());
        assertFalse(audit.getReason().isBlank());
        assertNotNull(audit.getTimestamp());
    }

    @Test
    void duplicateTransactionIdDoesNotCreateDuplicateFinancialImpactOrDuplicateAuditRecords() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = createCustomer("dup_" + suffix);
        String fromAcc = "DUP1_" + suffix;
        String toAcc = "DUP2_" + suffix;
        createAccount(customer, fromAcc, "2000.00", "ACTIVE");
        createAccount(customer, toAcc, "500.00", "ACTIVE");

        String txId = "AUDIT_TXN_DUP_" + suffix;
        TransferRequest request = new TransferRequest();
        request.setTransactionId(txId);
        request.setFromAccountNumber(fromAcc);
        request.setToAccountNumber(toAcc);
        request.setAmount(new BigDecimal("300.00"));

        // Sequential duplicate calls
        Transaction first = transactionService.transferMoney(request);
        Transaction second = transactionService.transferMoney(request);
        assertEquals(first.getId(), second.getId());

        // Concurrent duplicate calls
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        transactionService.transferMoney(request);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        } finally {
            executor.shutdown();
        }

        Account reloadedFrom = accountRepository.findByAccountNumber(fromAcc).orElseThrow();
        Account reloadedTo = accountRepository.findByAccountNumber(toAcc).orElseThrow();
        assertEquals(0, reloadedFrom.getBalance().compareTo(new BigDecimal("1700.00")));
        assertEquals(0, reloadedTo.getBalance().compareTo(new BigDecimal("800.00")));

        List<TransactionAudit> audits = transactionAuditRepository.findByTransactionId(txId);
        assertEquals(1, audits.size());
        assertEquals("SUCCESS", audits.get(0).getStatus());
        assertTrue(failedTransactionRepository.findByTransactionId(txId).isEmpty());
    }
}
