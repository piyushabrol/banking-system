package com.banking.banking_system.controller;

import com.banking.banking_system.entity.FailedTransaction;
import com.banking.banking_system.entity.TransactionAudit;
import com.banking.banking_system.repository.FailedTransactionRepository;
import com.banking.banking_system.repository.TransactionAuditRepository;
import com.banking.banking_system.security.CurrentUser;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ReportController {

    private final TransactionAuditRepository transactionAuditRepository;
    private final FailedTransactionRepository failedTransactionRepository;
    private final JdbcTemplate jdbcTemplate;
    private final CurrentUser currentUser;

    public ReportController(
            TransactionAuditRepository transactionAuditRepository,
            FailedTransactionRepository failedTransactionRepository,
            JdbcTemplate jdbcTemplate,
            CurrentUser currentUser) {
        this.transactionAuditRepository = transactionAuditRepository;
        this.failedTransactionRepository = failedTransactionRepository;
        this.jdbcTemplate = jdbcTemplate;
        this.currentUser = currentUser;
    }

    @GetMapping("/audit")
    public List<TransactionAudit> getAuditLogs() {
        return transactionAuditRepository.findAll(
                org.springframework.data.domain.PageRequest.of(
                        0, 250, Sort.by(Sort.Direction.DESC, "timestamp", "id")))
                .getContent();
    }

    @GetMapping("/failed-transactions")
    public List<FailedTransaction> getFailedTransactions() {
        return failedTransactionRepository.findAll(
                org.springframework.data.domain.PageRequest.of(
                        0, 250, Sort.by(Sort.Direction.DESC, "createdAt", "id")))
                .getContent();
    }

    @GetMapping("/reports/summary")
    public Map<String, Object> getDashboardSummary() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCustomers", jdbcTemplate.queryForObject("SELECT COUNT(*) FROM customer", Long.class));
        summary.put("totalAccounts", jdbcTemplate.queryForObject("SELECT COUNT(*) FROM account", Long.class));
        summary.put("activeAccounts", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM account WHERE status = 'ACTIVE'", Long.class));
        summary.put("totalLiquidity", jdbcTemplate.queryForObject(
                "SELECT COALESCE(SUM(balance), 0.00) FROM account", java.math.BigDecimal.class));
        summary.put("totalTransactions", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions", Long.class));
        summary.put("successfulTransactions", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE status = 'SUCCESS'", Long.class));
        summary.put("totalAuditRecords", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_audit", Long.class));
        summary.put("totalFailedRecords", jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM failed_transaction", Long.class));
        return summary;
    }

    @GetMapping("/reports/top-accounts")
    public List<Map<String, Object>> getTopAccountsByVolume() {
        String sql = """
                SELECT
                    a.account_number AS accountNumber,
                    c.name AS customerName,
                    a.status AS accountStatus,
                    COUNT(ledger.tx_id) AS transactionCount,
                    COALESCE(SUM(ledger.amount), 0.00) AS totalVolume
                FROM account a
                INNER JOIN customer c
                    ON c.id = a.customer_id
                INNER JOIN (
                    SELECT t.source_account_id AS account_id, t.id AS tx_id, t.amount
                    FROM transactions t
                    WHERE t.source_account_id IS NOT NULL
                      AND t.status = 'SUCCESS'
                    UNION ALL
                    SELECT t.destination_account_id AS account_id, t.id AS tx_id, t.amount
                    FROM transactions t
                    WHERE t.destination_account_id IS NOT NULL
                      AND t.status = 'SUCCESS'
                ) AS ledger
                    ON ledger.account_id = a.id
                GROUP BY a.id, a.account_number, c.name, a.status
                ORDER BY totalVolume DESC, transactionCount DESC
                LIMIT 10
                """;
        return jdbcTemplate.queryForList(sql);
    }

    @GetMapping("/reports/failed-by-reason")
    public List<Map<String, Object>> getFailedTransactionsGroupedByReason() {
        String sql = """
                SELECT
                    ft.error_category AS errorCategory,
                    ft.reason AS reason,
                    COUNT(*) AS failureCount,
                    ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER (), 2) AS percentageOfFailures,
                    MIN(ft.created_at) AS firstSeenAt,
                    MAX(ft.created_at) AS lastSeenAt
                FROM failed_transaction ft
                GROUP BY ft.error_category, ft.reason
                ORDER BY failureCount DESC, ft.error_category ASC
                """;
        return jdbcTemplate.queryForList(sql);
    }

    @GetMapping("/reports/daily-volume")
    public List<Map<String, Object>> getDailyTransactionVolume() {
        String sql = """
                SELECT
                    DATE(t.created_at) AS transactionDate,
                    t.type AS transactionType,
                    COUNT(*) AS transactionCount,
                    SUM(t.amount) AS totalAmount,
                    ROUND(AVG(t.amount), 2) AS averageAmount
                FROM transactions t
                WHERE t.status = 'SUCCESS'
                GROUP BY DATE(t.created_at), t.type
                ORDER BY transactionDate DESC, transactionType ASC
                """;
        return jdbcTemplate.queryForList(sql);
    }

    @GetMapping("/reports/active-accounts")
    public List<Map<String, Object>> getAccountsWithMoreThanNTransactions(
            @RequestParam(defaultValue = "2") int minTransactions) {
        String sql = """
                SELECT
                    a.account_number AS accountNumber,
                    c.name AS customerName,
                    c.email AS customerEmail,
                    COUNT(*) AS totalTransactions,
                    SUM(CASE WHEN t.source_account_id = a.id THEN t.amount ELSE 0.00 END) AS totalDebited,
                    SUM(CASE WHEN t.destination_account_id = a.id THEN t.amount ELSE 0.00 END) AS totalCredited
                FROM account a
                INNER JOIN customer c
                    ON c.id = a.customer_id
                INNER JOIN transactions t
                    ON t.source_account_id = a.id OR t.destination_account_id = a.id
                WHERE t.status = 'SUCCESS'
                GROUP BY a.id, a.account_number, c.name, c.email
                HAVING COUNT(*) > ?
                ORDER BY totalTransactions DESC, a.account_number ASC
                """;
        return jdbcTemplate.queryForList(sql, minTransactions);
    }

    @GetMapping("/reports/customer-history/{customerId}")
    public List<Map<String, Object>> getCustomerTransactionHistory(@PathVariable Long customerId) {
        currentUser.requireCustomerAccess(customerId);
        String sql = """
                SELECT
                    c.id AS customerId,
                    c.name AS customerName,
                    a.account_number AS customerAccount,
                    t.transaction_id AS transactionId,
                    t.type AS transactionType,
                    CASE
                        WHEN t.type = 'DEPOSIT' THEN 'CREDIT'
                        WHEN t.type = 'WITHDRAWAL' THEN 'DEBIT'
                        WHEN t.source_account_id = a.id THEN 'DEBIT (OUTGOING TRANSFER)'
                        ELSE 'CREDIT (INCOMING TRANSFER)'
                    END AS flowDirection,
                    src.account_number AS sourceAccount,
                    dst.account_number AS destinationAccount,
                    t.amount AS amount,
                    t.status AS status,
                    ta.reason AS auditReason,
                    t.created_at AS createdAt
                FROM customer c
                INNER JOIN account a
                    ON a.customer_id = c.id
                INNER JOIN transactions t
                    ON t.source_account_id = a.id OR t.destination_account_id = a.id
                LEFT JOIN account src
                    ON src.id = t.source_account_id
                LEFT JOIN account dst
                    ON dst.id = t.destination_account_id
                LEFT JOIN transaction_audit ta
                    ON ta.transaction_id = t.transaction_id
                   AND ta.status = t.status
                WHERE c.id = ?
                ORDER BY t.created_at DESC, t.id DESC
                """;
        return jdbcTemplate.queryForList(sql, customerId);
    }

    @GetMapping("/reports/customer-failed/{customerId}")
    public List<Map<String, Object>> getCustomerFailedTransactions(@PathVariable Long customerId) {
        currentUser.requireCustomerAccess(customerId);
        String sql = """
                SELECT DISTINCT
                    ft.id AS id,
                    ft.transaction_id AS transactionId,
                    ft.action AS action,
                    ft.source_account_number AS sourceAccount,
                    ft.destination_account_number AS destinationAccount,
                    ft.error_category AS errorCategory,
                    ft.reason AS reason,
                    ft.created_at AS createdAt
                FROM failed_transaction ft
                INNER JOIN account a
                    ON a.account_number = ft.source_account_number
                    OR a.account_number = ft.destination_account_number
                WHERE a.customer_id = ?
                ORDER BY ft.created_at DESC, ft.id DESC
                """;
        return jdbcTemplate.queryForList(sql, customerId);
    }
}
