-- =============================================================================
-- Banking Transaction Processing System - Query Plan & Index Analysis
-- Runs EXPLAIN and EXPLAIN ANALYZE on core operational and reporting queries.
-- =============================================================================

USE banking_db;

-- 1. Point lookup with pessimistic write lock (used by every deposit, withdrawal, transfer)
-- Expected: type = const / eq_ref using UNIQUE index uk_account_number (1 row scanned)
EXPLAIN
SELECT id, account_number, balance, status
FROM account
WHERE account_number = 'ACC1001'
FOR UPDATE;

EXPLAIN ANALYZE
SELECT id, account_number, balance, status
FROM account
WHERE account_number = 'ACC1001'
FOR UPDATE;

-- 2. Report 1: Top 10 accounts by transaction volume
-- Expected: Uses idx_tx_source_created and idx_tx_dest_created / idx_tx_status_type_created
EXPLAIN
SELECT
    a.account_number,
    c.name AS customer_name,
    COUNT(ledger.tx_id) AS transaction_count,
    COALESCE(SUM(ledger.amount), 0.00) AS total_volume
FROM account a
INNER JOIN customer c ON c.id = a.customer_id
INNER JOIN (
    SELECT t.source_account_id AS account_id, t.id AS tx_id, t.amount
    FROM transactions t
    WHERE t.source_account_id IS NOT NULL AND t.status = 'SUCCESS'
    UNION ALL
    SELECT t.destination_account_id AS account_id, t.id AS tx_id, t.amount
    FROM transactions t
    WHERE t.destination_account_id IS NOT NULL AND t.status = 'SUCCESS'
) AS ledger ON ledger.account_id = a.id
GROUP BY a.id, a.account_number, c.name
ORDER BY total_volume DESC
LIMIT 10;

EXPLAIN ANALYZE
SELECT
    a.account_number,
    c.name AS customer_name,
    COUNT(ledger.tx_id) AS transaction_count,
    COALESCE(SUM(ledger.amount), 0.00) AS total_volume
FROM account a
INNER JOIN customer c ON c.id = a.customer_id
INNER JOIN (
    SELECT t.source_account_id AS account_id, t.id AS tx_id, t.amount
    FROM transactions t
    WHERE t.source_account_id IS NOT NULL AND t.status = 'SUCCESS'
    UNION ALL
    SELECT t.destination_account_id AS account_id, t.id AS tx_id, t.amount
    FROM transactions t
    WHERE t.destination_account_id IS NOT NULL AND t.status = 'SUCCESS'
) AS ledger ON ledger.account_id = a.id
GROUP BY a.id, a.account_number, c.name
ORDER BY total_volume DESC
LIMIT 10;

-- 3. Report 3: Daily transaction amount by transaction type
-- Expected: Index range/ref scan on idx_tx_status_type_created
EXPLAIN
SELECT
    DATE(t.created_at) AS transaction_date,
    t.type AS transaction_type,
    COUNT(*) AS transaction_count,
    SUM(t.amount) AS total_amount
FROM transactions t
WHERE t.status = 'SUCCESS'
GROUP BY DATE(t.created_at), t.type
ORDER BY transaction_date DESC, transaction_type ASC;

EXPLAIN ANALYZE
SELECT
    DATE(t.created_at) AS transaction_date,
    t.type AS transaction_type,
    COUNT(*) AS transaction_count,
    SUM(t.amount) AS total_amount
FROM transactions t
WHERE t.status = 'SUCCESS'
GROUP BY DATE(t.created_at), t.type
ORDER BY transaction_date DESC, transaction_type ASC;

-- 4. Report 5: Complete transaction history for a customer
-- Expected: Uses uk_customer_email -> idx_account_customer_id -> index_merge on
-- idx_tx_source_created & idx_tx_dest_created -> idx_audit_transaction_id
EXPLAIN
SELECT
    c.name AS customer_name,
    a.account_number,
    t.transaction_id,
    t.type,
    t.amount,
    t.status,
    ta.reason,
    t.created_at
FROM customer c
INNER JOIN account a ON a.customer_id = c.id
INNER JOIN transactions t ON t.source_account_id = a.id OR t.destination_account_id = a.id
LEFT JOIN transaction_audit ta ON ta.transaction_id = t.transaction_id AND ta.status = t.status
WHERE c.email = 'aarav.sharma@bankdemo.com'
ORDER BY t.created_at DESC;

EXPLAIN ANALYZE
SELECT
    c.name AS customer_name,
    a.account_number,
    t.transaction_id,
    t.type,
    t.amount,
    t.status,
    ta.reason,
    t.created_at
FROM customer c
INNER JOIN account a ON a.customer_id = c.id
INNER JOIN transactions t ON t.source_account_id = a.id OR t.destination_account_id = a.id
LEFT JOIN transaction_audit ta ON ta.transaction_id = t.transaction_id AND ta.status = t.status
WHERE c.email = 'aarav.sharma@bankdemo.com'
ORDER BY t.created_at DESC;
