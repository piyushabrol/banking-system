-- =============================================================================
-- Banking Transaction Processing System - Normalized MySQL 8 DDL Schema
-- Tables: customer, account, transactions, transaction_audit, failed_transaction
-- =============================================================================

CREATE DATABASE IF NOT EXISTS banking_db;
USE banking_db;

-- -----------------------------------------------------------------------------
-- 1. CUSTOMER: Master table for bank customers
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS customer (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(100) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_customer PRIMARY KEY (id),
    CONSTRAINT uk_customer_email UNIQUE (email),
    CONSTRAINT chk_customer_name_not_blank CHECK (CHAR_LENGTH(TRIM(name)) > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 2. ACCOUNT: Bank accounts linked to customers with non-negative balance guard
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS account (
    id BIGINT NOT NULL AUTO_INCREMENT,
    account_number VARCHAR(20) NOT NULL,
    balance DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    customer_id BIGINT NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_account PRIMARY KEY (id),
    CONSTRAINT uk_account_number UNIQUE (account_number),
    CONSTRAINT fk_account_customer FOREIGN KEY (customer_id) REFERENCES customer (id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_account_balance_non_negative CHECK (balance >= 0.00),
    CONSTRAINT chk_account_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Index to accelerate customer -> accounts joins (Report 5: customer tx history)
CREATE INDEX idx_account_customer_id ON account (customer_id);

-- -----------------------------------------------------------------------------
-- 3. TRANSACTIONS: Monetary ledger for DEPOSIT, WITHDRAWAL, and TRANSFER
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transactions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transaction_id VARCHAR(50) NOT NULL,
    source_account_id BIGINT NULL,
    destination_account_id BIGINT NULL,
    amount DECIMAL(15, 2) NOT NULL,
    type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    failure_reason VARCHAR(255) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_transactions PRIMARY KEY (id),
    CONSTRAINT uk_transactions_transaction_id UNIQUE (transaction_id),
    CONSTRAINT fk_transactions_source_account FOREIGN KEY (source_account_id) REFERENCES account (id)
        ON DELETE RESTRICT,
    CONSTRAINT fk_transactions_destination_account FOREIGN KEY (destination_account_id) REFERENCES account (id)
        ON DELETE RESTRICT,
    CONSTRAINT chk_transactions_amount_positive CHECK (amount > 0.00),
    CONSTRAINT chk_transactions_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER')),
    CONSTRAINT chk_transactions_status CHECK (status IN ('PENDING', 'SUCCESS', 'FAILED', 'REJECTED')),
    CONSTRAINT chk_transactions_accounts_present CHECK (
        source_account_id IS NOT NULL OR destination_account_id IS NOT NULL
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Workload-justified indexes on transactions:
-- 1. Account history, Top 10 accounts by volume, and > N transactions reports
CREATE INDEX idx_tx_source_created ON transactions (source_account_id, created_at);
CREATE INDEX idx_tx_dest_created ON transactions (destination_account_id, created_at);
-- 2. Daily transaction volume aggregation by type and status
CREATE INDEX idx_tx_status_type_created ON transactions (status, type, created_at);
-- 3. Time-ordered ledger scans
CREATE INDEX idx_tx_created_at ON transactions (created_at);

-- -----------------------------------------------------------------------------
-- 4. TRANSACTION_AUDIT: Business audit trail for both SUCCESS and FAILED outcomes
--    Note: transaction_id is intentionally nullable and not a hard FK to
--    transactions(transaction_id) because failed/rejected transactions roll back
--    the main ledger insert while preserving the audit record via REQUIRES_NEW.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS transaction_audit (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transaction_id VARCHAR(100) NULL,
    action VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    timestamp DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_transaction_audit PRIMARY KEY (id),
    CONSTRAINT chk_audit_status CHECK (status IN ('SUCCESS', 'FAILED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE INDEX idx_audit_transaction_id ON transaction_audit (transaction_id);
CREATE INDEX idx_audit_action_status_ts ON transaction_audit (action, status, timestamp);

-- -----------------------------------------------------------------------------
-- 5. FAILED_TRANSACTION: Categorized failure records for operational investigation
--    Note: Preserves rolled-back & pre-validation failures with error_category.
-- -----------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS failed_transaction (
    id BIGINT NOT NULL AUTO_INCREMENT,
    transaction_id VARCHAR(100) NULL,
    action VARCHAR(30) NOT NULL,
    source_account_number VARCHAR(20) NULL,
    destination_account_number VARCHAR(20) NULL,
    error_category VARCHAR(50) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_failed_transaction PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE INDEX idx_failed_tx_transaction_id ON failed_transaction (transaction_id);
CREATE INDEX idx_failed_tx_error_category ON failed_transaction (error_category);
CREATE INDEX idx_failed_tx_created_at ON failed_transaction (created_at);
CREATE INDEX idx_failed_tx_source_acc ON failed_transaction (source_account_number);
CREATE INDEX idx_failed_tx_dest_acc ON failed_transaction (destination_account_number);
