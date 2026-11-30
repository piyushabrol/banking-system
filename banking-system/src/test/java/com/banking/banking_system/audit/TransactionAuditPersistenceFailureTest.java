package com.banking.banking_system.audit;

import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.repository.TransactionRepository;
import com.banking.banking_system.service.AccountService;
import com.banking.banking_system.service.TransactionAuditService;
import com.banking.banking_system.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;

@SpringBootTest
public class TransactionAuditPersistenceFailureTest {

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountService accountService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @MockitoSpyBean
    private TransactionAuditService transactionAuditService;

    @Test
    void auditFailureDuringTransferDoesNotReturnSuccessAndRollsBackAllChanges() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = new Customer();
        customer.setName("Audit Fail User " + suffix);
        customer.setEmail("audit_fail_" + suffix + "@example.com");
        customer = customerRepository.save(customer);

        Account fromAccount = new Account();
        fromAccount.setAccountNumber("AF1_" + suffix);
        fromAccount.setBalance(new BigDecimal("1000.00"));
        fromAccount.setCustomer(customer);
        accountRepository.save(fromAccount);

        Account toAccount = new Account();
        toAccount.setAccountNumber("AF2_" + suffix);
        toAccount.setBalance(new BigDecimal("500.00"));
        toAccount.setCustomer(customer);
        accountRepository.save(toAccount);

        doThrow(new IllegalStateException("Audit storage failure"))
                .when(transactionAuditService)
                .recordSuccess(anyString(), anyString(), anyString());

        String txId = "AUDIT_PERSIST_FAIL_" + suffix;
        TransferRequest request = new TransferRequest();
        request.setTransactionId(txId);
        request.setFromAccountNumber(fromAccount.getAccountNumber());
        request.setToAccountNumber(toAccount.getAccountNumber());
        request.setAmount(new BigDecimal("200.00"));

        assertThrows(IllegalStateException.class, () -> transactionService.transferMoney(request));

        Account reloadedFrom = accountRepository.findByAccountNumber(fromAccount.getAccountNumber()).orElseThrow();
        Account reloadedTo = accountRepository.findByAccountNumber(toAccount.getAccountNumber()).orElseThrow();
        assertEquals(0, reloadedFrom.getBalance().compareTo(new BigDecimal("1000.00")));
        assertEquals(0, reloadedTo.getBalance().compareTo(new BigDecimal("500.00")));
        assertTrue(transactionRepository.findByTransactionId(txId).isEmpty());
    }

    @Test
    void auditFailureDuringDepositDoesNotReturnSuccessAndRollsBackBalance() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = new Customer();
        customer.setName("Audit Fail Dep " + suffix);
        customer.setEmail("audit_fail_dep_" + suffix + "@example.com");
        customer = customerRepository.save(customer);

        Account account = new Account();
        account.setAccountNumber("AFD_" + suffix);
        account.setBalance(new BigDecimal("1000.00"));
        account.setCustomer(customer);
        accountRepository.save(account);

        doThrow(new IllegalStateException("Audit storage failure"))
                .when(transactionAuditService)
                .recordSuccess(anyString(), anyString(), anyString());

        assertThrows(IllegalStateException.class,
                () -> accountService.depositMoney(account.getAccountNumber(), new BigDecimal("250.00")));

        Account reloaded = accountRepository.findByAccountNumber(account.getAccountNumber()).orElseThrow();
        assertEquals(0, reloaded.getBalance().compareTo(new BigDecimal("1000.00")));
    }
}
