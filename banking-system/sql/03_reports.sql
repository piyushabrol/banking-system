-- =============================================================================
-- Banking Transaction Processing System - 5 Mandatory Reporting SQL Queries
-- Demonstrates JOINs, UNION ALL, aggregates, GROUP BY, HAVING, filtering,
-- and window functions.
-- =============================================================================

USE banking_db;

-- -----------------------------------------------------------------------------
-- REPORT 1: Top 10 accounts by transaction volume
-- Counts both outgoing (source) and incoming (destination) successful movements
-- per account so deposits, withdrawals, and transfers are all reflected fairly.
-- -----------------------------------------------------------------------------
SELECT
    a.account_number,
    c.name AS customer_name,
    a.status AS account_status,
    COUNT(ledger.tx_id) AS transaction_count,
    COALESCE(SUM(ledger.amount), 0.00) AS total_volume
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
ORDER BY total_volume DESC, transaction_count DESC
LIMIT 10;

-- -----------------------------------------------------------------------------
-- REPORT 2: Failed transactions grouped by reason
-- Uses failed_transaction (populated alongside transaction_audit on every
-- rollback/rejection) to group operational failures by category and reason.
-- -----------------------------------------------------------------------------
SELECT
    ft.error_category,
    ft.reason,
    COUNT(*) AS failure_count,
    ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER (), 2) AS percentage_of_failures,
    MIN(ft.created_at) AS first_seen_at,
    MAX(ft.created_at) AS last_seen_at
FROM failed_transaction ft
GROUP BY ft.error_category, ft.reason
ORDER BY failure_count DESC, ft.error_category ASC;

-- -----------------------------------------------------------------------------
-- REPORT 3: Daily transaction amount by transaction type
-- Aggregates successful transaction counts, total amount, and average ticket size
-- grouped by calendar date and operation type.
-- -----------------------------------------------------------------------------
SELECT
    DATE(t.created_at) AS transaction_date,
    t.type AS transaction_type,
    COUNT(*) AS transaction_count,
    SUM(t.amount) AS total_amount,
    ROUND(AVG(t.amount), 2) AS average_amount
FROM transactions t
WHERE t.status = 'SUCCESS'
GROUP BY DATE(t.created_at), t.type
ORDER BY transaction_date DESC, transaction_type ASC;

-- -----------------------------------------------------------------------------
-- REPORT 4: Accounts with more than N transactions
-- Adjust @min_transactions as needed (default = 2).
-- -----------------------------------------------------------------------------
SET @min_transactions = 2;

SELECT
    a.account_number,
    c.name AS customer_name,
    c.email AS customer_email,
    COUNT(*) AS total_transactions,
    SUM(CASE WHEN t.source_account_id = a.id THEN t.amount ELSE 0.00 END) AS total_debited,
    SUM(CASE WHEN t.destination_account_id = a.id THEN t.amount ELSE 0.00 END) AS total_credited
FROM account a
INNER JOIN customer c
    ON c.id = a.customer_id
INNER JOIN transactions t
    ON t.source_account_id = a.id OR t.destination_account_id = a.id
WHERE t.status = 'SUCCESS'
GROUP BY a.id, a.account_number, c.name, c.email
HAVING COUNT(*) > @min_transactions
ORDER BY total_transactions DESC, a.account_number ASC;

-- -----------------------------------------------------------------------------
-- REPORT 5: Complete transaction history for a customer
-- Joins customer -> account -> transactions -> transaction_audit for full
-- end-to-end traceability of every deposit, withdrawal, and transfer.
-- -----------------------------------------------------------------------------
SET @target_customer_email = 'aarav.sharma@bankdemo.com';

SELECT
    c.id AS customer_id,
    c.name AS customer_name,
    a.account_number AS customer_account,
    t.transaction_id,
    t.type AS transaction_type,
    CASE
        WHEN t.type = 'DEPOSIT' THEN 'CREDIT'
        WHEN t.type = 'WITHDRAWAL' THEN 'DEBIT'
        WHEN t.source_account_id = a.id THEN 'DEBIT (OUTGOING TRANSFER)'
        ELSE 'CREDIT (INCOMING TRANSFER)'
    END AS flow_direction,
    src.account_number AS source_account,
    dst.account_number AS destination_account,
    t.amount,
    t.status,
    ta.reason AS audit_reason,
    t.created_at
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
WHERE c.email = @target_customer_email
ORDER BY t.created_at DESC, t.id DESC;
