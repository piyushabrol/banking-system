
package com.banking.banking_system.concurrency;

import com.banking.banking_system.service.AccountService;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.repository.TransactionRepository;
import com.banking.banking_system.service.TransactionService;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class TransactionConcurrencyTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    // TEST 1: Same transaction requested by 10 threads
    @Test
    void testConcurrentTransfers() throws Exception {

        Customer customer = new Customer();
        customer.setName("Test Customer");
        customer.setEmail("test@example.com");
        customer = customerRepository.save(customer);

        Account account1 = new Account();
        account1.setAccountNumber("TEST1001");
        account1.setBalance(new BigDecimal("10000"));
        account1.setCustomer(customer);
        accountRepository.save(account1);

        
        Account account2 = new Account();
        account2.setAccountNumber("TEST1002");
        account2.setBalance(new BigDecimal("5000"));
        account2.setCustomer(customer);
        accountRepository.save(account2);

        TransferRequest request = new TransferRequest();
        request.setTransactionId("CONCURRENT_TXN_001");
        request.setFromAccountNumber("TEST1001");
        request.setToAccountNumber("TEST1002");
        request.setAmount(new BigDecimal("1000"));

        int numberOfThreads = 10;

        ExecutorService executor =
                Executors.newFixedThreadPool(numberOfThreads);

        CountDownLatch ready = new CountDownLatch(numberOfThreads);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<?>> futures = new ArrayList<>();

        try {
            for (int i = 0; i < numberOfThreads; i++) {

                Future<?> future = executor.submit(() -> {
                    ready.countDown();

                    try {
                        start.await();
                        transactionService.transferMoney(request);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException(e);
                    }

                    return null;
                });

                futures.add(future);
            }

            ready.await();
            start.countDown();

            for (Future<?> future : futures) {
                future.get();
            }

        } finally {
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Executor did not terminate in time");
        }

        Account updatedAccount1 = accountRepository
                .findByAccountNumber("TEST1001")
                .orElseThrow();

        Account updatedAccount2 = accountRepository
                .findByAccountNumber("TEST1002")
                .orElseThrow();

        assertEquals(0, updatedAccount1.getBalance()
                .compareTo(new BigDecimal("9000")));

        assertEquals(0, updatedAccount2.getBalance()
                .compareTo(new BigDecimal("6000")));

        assertTrue(transactionRepository
                .findByTransactionId("CONCURRENT_TXN_001")
                .isPresent());
    }

    // TEST 2: Opposite-direction transfers
    @Test
    void testOppositeDirectionTransfers() throws Exception {

        Customer customer = new Customer();
        customer.setName("Deadlock Test Customer");
        customer.setEmail("deadlock@example.com");
        customer = customerRepository.save(customer);

        Account accountA = new Account();
        accountA.setAccountNumber("DEAD1001");
        accountA.setBalance(new BigDecimal("10000"));
        accountA.setCustomer(customer);
        accountRepository.save(accountA);

        Account accountB = new Account();
        accountB.setAccountNumber("DEAD1002");
        accountB.setBalance(new BigDecimal("5000"));
        accountB.setCustomer(customer);
        accountRepository.save(accountB);

        TransferRequest request1 = new TransferRequest();
        request1.setTransactionId("DEAD_TXN_001");
        request1.setFromAccountNumber("DEAD1001");
        request1.setToAccountNumber("DEAD1002");
        request1.setAmount(new BigDecimal("1000"));

        TransferRequest request2 = new TransferRequest();
        request2.setTransactionId("DEAD_TXN_002");
        request2.setFromAccountNumber("DEAD1002");
        request2.setToAccountNumber("DEAD1001");
        request2.setAmount(new BigDecimal("500"));

        ExecutorService executor = Executors.newFixedThreadPool(2);

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);

        try {
            Future<?> future1 = executor.submit(() -> {
                ready.countDown();

                try {
                    start.await();
                    transactionService.transferMoney(request1);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            });

            Future<?> future2 = executor.submit(() -> {
                ready.countDown();

                try {
                    start.await();
                    transactionService.transferMoney(request2);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(e);
                }
            });

            ready.await();
            start.countDown();

            future1.get();
            future2.get();

        } finally {
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Executor did not terminate in time");
        }

        Account updatedA = accountRepository
                .findByAccountNumber("DEAD1001")
                .orElseThrow();

        Account updatedB = accountRepository
                .findByAccountNumber("DEAD1002")
                .orElseThrow();

        assertEquals(0, updatedA.getBalance()
                .compareTo(new BigDecimal("9500")));

        assertEquals(0, updatedB.getBalance()
                .compareTo(new BigDecimal("5500")));

        assertTrue(transactionRepository
                .findByTransactionId("DEAD_TXN_001")
                .isPresent());

        assertTrue(transactionRepository
                .findByTransactionId("DEAD_TXN_002")
                .isPresent());
    }

    // TEST 3: Concurrent withdrawals - ₹10,000 balance,
    // ₹7,000 and ₹5,000 withdrawals
    @Test
    void testConcurrentWithdrawals() throws Exception {

        Customer customer = new Customer();
        customer.setName("Withdrawal Concurrency Customer");
        customer.setEmail("withdrawal_concurrency@example.com");
        customer = customerRepository.save(customer);

        Account account = new Account();
        account.setAccountNumber("WITHDRAW1001");
        account.setBalance(new BigDecimal("10000"));
        account.setCustomer(customer);
        accountRepository.save(account);

        int numberOfThreads = 2;

        ExecutorService executor =
                Executors.newFixedThreadPool(numberOfThreads);

        CountDownLatch ready = new CountDownLatch(numberOfThreads);
        CountDownLatch start = new CountDownLatch(1);

        List<Future<Boolean>> futures = new ArrayList<>();

        try {
            // Thread A: Withdraw ₹7,000
            Future<Boolean> future1 = executor.submit(() -> {
                ready.countDown();

                try {
                    start.await();

                    accountService.withdrawMoney(
                            "WITHDRAW1001",
                            new BigDecimal("7000"));

                    return true;

                } catch (InsufficientBalanceException ex) {
                    return false;

                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                }
            });

            // Thread B: Withdraw ₹5,000
            Future<Boolean> future2 = executor.submit(() -> {
                ready.countDown();

                try {
                    start.await();

                    accountService.withdrawMoney(
                            "WITHDRAW1001",
                            new BigDecimal("5000"));

                    return true;

                } catch (InsufficientBalanceException ex) {
                    return false;

                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException(ex);
                }
            });

            futures.add(future1);
            futures.add(future2);

            // Wait until both threads are ready
            ready.await();

            // Start both withdrawals together
            start.countDown();

            int successfulWithdrawals = 0;

            for (Future<Boolean> future : futures) {
                if (future.get()) {
                    successfulWithdrawals++;
                }
            }

            // Exactly one withdrawal must succeed
            assertEquals(1, successfulWithdrawals,
                    "Exactly one withdrawal should succeed");

        } finally {
            executor.shutdown();
            assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS),
                    "Executor did not terminate in time");
        }

        // Verify final account balance
        Account updatedAccount = accountRepository
                .findByAccountNumber("WITHDRAW1001")
                .orElseThrow();

        BigDecimal finalBalance = updatedAccount.getBalance();

        // Balance must never become negative
        assertTrue(finalBalance.compareTo(BigDecimal.ZERO) >= 0,
                "Account balance must never be negative");

        // Final balance must be ₹3,000 or ₹5,000
        assertTrue(
                finalBalance.compareTo(new BigDecimal("3000")) == 0
                        || finalBalance.compareTo(new BigDecimal("5000")) == 0,
                "Final balance must be ₹3,000 or ₹5,000"
        );
    }
}
