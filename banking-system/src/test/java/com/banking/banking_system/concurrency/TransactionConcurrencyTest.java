
package com.banking.banking_system.concurrency;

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

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class TransactionConcurrencyTest {

    @Autowired
    private TransactionService transactionService;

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

        // Create customer
        Customer customer = new Customer();
        customer.setName("Deadlock Test Customer");
        customer.setEmail("deadlock@example.com");
        customer = customerRepository.save(customer);

        // Create Account A
        Account accountA = new Account();
        accountA.setAccountNumber("DEAD1001");
        accountA.setBalance(new BigDecimal("10000"));
        accountA.setCustomer(customer);
        accountRepository.save(accountA);

        // Create Account B
        Account accountB = new Account();
        accountB.setAccountNumber("DEAD1002");
        accountB.setBalance(new BigDecimal("5000"));
        accountB.setCustomer(customer);
        accountRepository.save(accountB);

        // Transfer A -> B
        TransferRequest request1 = new TransferRequest();
        request1.setTransactionId("DEAD_TXN_001");
        request1.setFromAccountNumber("DEAD1001");
        request1.setToAccountNumber("DEAD1002");
        request1.setAmount(new BigDecimal("1000"));

        // Transfer B -> A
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
        }

        // Verify final balances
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

        // Verify both transactions exist
        assertTrue(transactionRepository
                .findByTransactionId("DEAD_TXN_001")
                .isPresent());

        assertTrue(transactionRepository
                .findByTransactionId("DEAD_TXN_002")
                .isPresent());
    }
}
