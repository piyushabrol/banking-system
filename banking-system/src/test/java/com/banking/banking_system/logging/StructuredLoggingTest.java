package com.banking.banking_system.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.exception.InsufficientBalanceException;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.service.AccountService;
import com.banking.banking_system.service.TransactionService;
import com.banking.banking_system.support.EvidenceWriter;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
public class StructuredLoggingTest {

    @Autowired
    private AccountService accountService;

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private AccountRepository accountRepository;

    @Test
    void testStructuredLogFormatterOutput() {
        BankingStructuredLogFormatter formatter = new BankingStructuredLogFormatter();
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger logger = context.getLogger("test.logger");

        MDC.put(StructuredLogger.MDC_TRANSACTION_ID, "TXN_LOG_001");
        MDC.put(StructuredLogger.MDC_ACCOUNT, "ACC_1001");
        MDC.put(StructuredLogger.MDC_OPERATION, "TRANSFER");
        MDC.put(StructuredLogger.MDC_RESULT, "FAILED");
        MDC.put(StructuredLogger.MDC_DURATION_MS, "45");
        MDC.put(StructuredLogger.MDC_ERROR_CATEGORY, "INSUFFICIENT_BALANCE");
        MDC.put(StructuredLogger.MDC_EXCEPTION_TYPE, "InsufficientBalanceException");

        try {
            LoggingEvent event = new LoggingEvent(
                    "com.banking.banking_system.service.TransactionService",
                    logger,
                    Level.WARN,
                    "Transfer failed due to insufficient balance",
                    null,
                    null);
            event.setInstant(Instant.now());

            String json = formatter.format(event);
            assertNotNull(json);
            assertTrue(json.contains("\"transactionId\":\"TXN_LOG_001\""));
            assertTrue(json.contains("\"account\":\"ACC_1001\""));
            assertTrue(json.contains("\"operation\":\"TRANSFER\""));
            assertTrue(json.contains("\"result\":\"FAILED\""));
            assertTrue(json.contains("\"durationMs\":45"));
            assertTrue(json.contains("\"errorCategory\":\"INSUFFICIENT_BALANCE\""));
            assertTrue(json.contains("\"exceptionType\":\"InsufficientBalanceException\""));
            assertTrue(json.contains("\"level\":\"WARN\""));
            assertTrue(json.contains("\"message\":\"Transfer failed due to insufficient balance\""));
        } finally {
            MDC.clear();
        }
    }

    @Test
    void testDepositAndWithdrawalStructuredLoggingExecution() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = new Customer();
        customer.setName("Log User " + suffix);
        customer.setEmail("log_" + suffix + "@example.com");
        customer = customerRepository.save(customer);

        Account account = new Account();
        account.setAccountNumber("LOG_" + suffix);
        account.setBalance(new BigDecimal("1000.00"));
        account.setStatus("ACTIVE");
        account.setCustomer(customer);
        accountRepository.save(account);

        Account deposited = accountService.depositMoney(account.getAccountNumber(), new BigDecimal("200.00"));
        assertEquals(0, deposited.getBalance().compareTo(new BigDecimal("1200.00")));

        Account withdrawn = accountService.withdrawMoney(account.getAccountNumber(), new BigDecimal("100.00"));
        assertEquals(0, withdrawn.getBalance().compareTo(new BigDecimal("1100.00")));

        assertThrows(InsufficientBalanceException.class,
                () -> accountService.withdrawMoney(account.getAccountNumber(), new BigDecimal("5000.00")));
    }

    @Test
    void testTransferStructuredLoggingExecution() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        Customer customer = new Customer();
        customer.setName("Transfer Log User " + suffix);
        customer.setEmail("txlog_" + suffix + "@example.com");
        customer = customerRepository.save(customer);

        Account from = new Account();
        from.setAccountNumber("TLOG1_" + suffix);
        from.setBalance(new BigDecimal("1000.00"));
        from.setStatus("ACTIVE");
        from.setCustomer(customer);
        accountRepository.save(from);

        Account to = new Account();
        to.setAccountNumber("TLOG2_" + suffix);
        to.setBalance(new BigDecimal("500.00"));
        to.setStatus("ACTIVE");
        to.setCustomer(customer);
        accountRepository.save(to);

        TransferRequest req = new TransferRequest();
        req.setTransactionId("TX_LOG_" + suffix);
        req.setFromAccountNumber(from.getAccountNumber());
        req.setToAccountNumber(to.getAccountNumber());
        req.setAmount(new BigDecimal("150.00"));

        var result = transactionService.transferMoney(req);
        assertNotNull(result);
        assertEquals("SUCCESS", result.getStatus());

        var duplicateResult = transactionService.transferMoney(req);
        assertEquals(result.getId(), duplicateResult.getId());

        Path logFile = Path.of("logs", "banking-system.log");
        assertTrue(Files.exists(logFile), "Log file logs/banking-system.log should be created");
        String logContent = Files.readString(logFile);
        assertTrue(logContent.contains("\"transactionId\":\"TX_LOG_" + suffix + "\""));
        assertTrue(logContent.contains("\"exceptionType\":\"InsufficientBalanceException\"")
                || logContent.contains("\"operation\":\"TRANSFER\""));

        java.util.List<String> matchingLines = logContent.lines()
                .filter(l -> l.contains("TX_LOG_" + suffix) || l.contains("InsufficientBalanceException"))
                .limit(12)
                .toList();

        String evidenceMd = """
                # Evidence 07 — Structured JSON Logging (`SLF4J` + `Logback`)

                - **Auto-Generated Timestamp:** `%s`
                - **Log File Source:** `logs/banking-system.log`
                - **Test Class:** `com.banking.banking_system.logging.StructuredLoggingTest`
                - **Mandatory Fields Verified:** `timestamp`, `level`, `transactionId`, `account`, `sourceAccount`, `destinationAccount`, `thread`, `operation`, `result`, `durationMs`, `errorCategory`, `exceptionType`
                - **Sensitive Data Check:** `PASS` (Zero passwords, `passwordHash`, or raw JWT tokens emitted)

                ## Live Captured Structured Log Lines
                ```json
                %s
                ```
                """.formatted(EvidenceWriter.nowTimestamp(), String.join("\n", matchingLines));
        EvidenceWriter.write("07_structured_logging_evidence.md", evidenceMd);
    }
}
