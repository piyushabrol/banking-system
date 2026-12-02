-- =============================================================================
-- Banking Transaction Processing System - Seed Data Script
-- Populates customers, accounts, transactions, transaction_audit, failed_transaction
-- =============================================================================

USE banking_db;

-- Clean existing sample data in dependency-safe order (for repeatable SQL testing)
SET FOREIGN_KEY_CHECKS = 0;
TRUNCATE TABLE failed_transaction;
TRUNCATE TABLE transaction_audit;
TRUNCATE TABLE transactions;
TRUNCATE TABLE account;
TRUNCATE TABLE customer;
SET FOREIGN_KEY_CHECKS = 1;

-- -----------------------------------------------------------------------------
-- 1. Seed Customers
--    Default login password for all seeded demo customers: Pass@123
--    (Stored as BCrypt hash in password_hash)
-- -----------------------------------------------------------------------------
INSERT INTO customer (id, name, email, password_hash, created_at) VALUES
(1, 'Aarav Sharma',  'aarav.sharma@bankdemo.com',  '$2a$10$2TNpOD7RObUkR4ALZxMzHu5r5MZKiboIHFr2cUW935lOBmdqBJbPG', '2026-11-20 09:00:00.000000'),
(2, 'Priya Verma',   'priya.verma@bankdemo.com',   '$2a$10$2TNpOD7RObUkR4ALZxMzHu5r5MZKiboIHFr2cUW935lOBmdqBJbPG', '2026-11-20 09:15:00.000000'),
(3, 'Rohan Mehta',   'rohan.mehta@bankdemo.com',   '$2a$10$2TNpOD7RObUkR4ALZxMzHu5r5MZKiboIHFr2cUW935lOBmdqBJbPG', '2026-11-21 10:30:00.000000'),
(4, 'Sneha Kapoor',  'sneha.kapoor@bankdemo.com',  '$2a$10$2TNpOD7RObUkR4ALZxMzHu5r5MZKiboIHFr2cUW935lOBmdqBJbPG', '2026-11-22 11:00:00.000000'),
(5, 'Vikram Nair',   'vikram.nair@bankdemo.com',   '$2a$10$2TNpOD7RObUkR4ALZxMzHu5r5MZKiboIHFr2cUW935lOBmdqBJbPG', '2026-11-23 14:20:00.000000');

-- -----------------------------------------------------------------------------
-- 2. Seed Accounts (7 ACTIVE, 1 INACTIVE)
-- -----------------------------------------------------------------------------
INSERT INTO account (id, account_number, balance, status, customer_id, created_at) VALUES
(1, 'ACC1001', 50000.00, 'ACTIVE',   1, '2026-11-20 09:05:00.000000'),
(2, 'ACC1002', 25000.00, 'ACTIVE',   1, '2026-11-20 09:10:00.000000'),
(3, 'ACC2001', 75000.00, 'ACTIVE',   2, '2026-11-20 09:20:00.000000'),
(4, 'ACC3001', 40000.00, 'ACTIVE',   3, '2026-11-21 10:35:00.000000'),
(5, 'ACC3002', 12000.00, 'INACTIVE', 3, '2026-11-21 10:40:00.000000'),
(6, 'ACC4001', 90000.00, 'ACTIVE',   4, '2026-11-22 11:05:00.000000'),
(7, 'ACC5001', 35000.00, 'ACTIVE',   5, '2026-11-23 14:25:00.000000'),
(8, 'ACC5002', 15000.00, 'ACTIVE',   5, '2026-11-23 14:30:00.000000');

-- -----------------------------------------------------------------------------
-- 3. Seed Successful Transactions across multiple days & types
-- -----------------------------------------------------------------------------
INSERT INTO transactions (
    transaction_id, source_account_id, destination_account_id, amount, type, status, failure_reason, created_at
) VALUES
-- Day 1: 2026-11-25
('TXN-SEED-001', NULL, 1, 20000.00, 'DEPOSIT',    'SUCCESS', NULL, '2026-11-25 10:00:00.000000'),
('TXN-SEED-002', NULL, 3, 30000.00, 'DEPOSIT',    'SUCCESS', NULL, '2026-11-25 10:30:00.000000'),
('TXN-SEED-003', 1,    3, 12500.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-25 11:15:00.000000'),
('TXN-SEED-004', 3, NULL,  5000.00, 'WITHDRAWAL', 'SUCCESS', NULL, '2026-11-25 14:00:00.000000'),

-- Day 2: 2026-11-26
('TXN-SEED-005', 6,    4, 15000.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-26 09:45:00.000000'),
('TXN-SEED-006', 4,    7,  8000.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-26 11:20:00.000000'),
('TXN-SEED-007', NULL, 6, 25000.00, 'DEPOSIT',    'SUCCESS', NULL, '2026-11-26 15:10:00.000000'),
('TXN-SEED-008', 1, NULL,  3000.00, 'WITHDRAWAL', 'SUCCESS', NULL, '2026-11-26 16:40:00.000000'),

-- Day 3: 2026-11-27
('TXN-SEED-009', 1,    2,  4500.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-27 10:05:00.000000'),
('TXN-SEED-010', 2,    6,  6000.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-27 12:30:00.000000'),
('TXN-SEED-011', 7,    8,  2500.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-27 13:50:00.000000'),
('TXN-SEED-012', 6, NULL, 10000.00, 'WITHDRAWAL', 'SUCCESS', NULL, '2026-11-27 17:15:00.000000'),

-- Day 4: 2026-11-28
('TXN-SEED-013', NULL, 4, 18000.00, 'DEPOSIT',    'SUCCESS', NULL, '2026-11-28 09:30:00.000000'),
('TXN-SEED-014', 3,    1,  7500.00, 'TRANSFER',   'SUCCESS', NULL, '2026-11-28 11:45:00.000000'),
('TXN-SEED-015', 4, NULL,  2000.00, 'WITHDRAWAL', 'SUCCESS', NULL, '2026-11-28 16:00:00.000000');

-- -----------------------------------------------------------------------------
-- 4. Seed Transaction Audit Trail (SUCCESS + FAILED entries)
-- -----------------------------------------------------------------------------
INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp) VALUES
('TXN-SEED-001', 'DEPOSIT',    'SUCCESS', 'Deposit of 20000.00 completed successfully',    '2026-11-25 10:00:00.000000'),
('TXN-SEED-002', 'DEPOSIT',    'SUCCESS', 'Deposit of 30000.00 completed successfully',    '2026-11-25 10:30:00.000000'),
('TXN-SEED-003', 'TRANSFER',   'SUCCESS', 'Transfer of 12500.00 completed successfully',   '2026-11-25 11:15:00.000000'),
('TXN-SEED-004', 'WITHDRAWAL', 'SUCCESS', 'Withdrawal of 5000.00 completed successfully',  '2026-11-25 14:00:00.000000'),
('TXN-SEED-005', 'TRANSFER',   'SUCCESS', 'Transfer of 15000.00 completed successfully',   '2026-11-26 09:45:00.000000'),
('TXN-SEED-006', 'TRANSFER',   'SUCCESS', 'Transfer of 8000.00 completed successfully',    '2026-11-26 11:20:00.000000'),
('TXN-SEED-007', 'DEPOSIT',    'SUCCESS', 'Deposit of 25000.00 completed successfully',    '2026-11-26 15:10:00.000000'),
('TXN-SEED-008', 'WITHDRAWAL', 'SUCCESS', 'Withdrawal of 3000.00 completed successfully',  '2026-11-26 16:40:00.000000'),
('TXN-SEED-009', 'TRANSFER',   'SUCCESS', 'Transfer of 4500.00 completed successfully',    '2026-11-27 10:05:00.000000'),
('TXN-SEED-010', 'TRANSFER',   'SUCCESS', 'Transfer of 6000.00 completed successfully',    '2026-11-27 12:30:00.000000'),
('TXN-SEED-011', 'TRANSFER',   'SUCCESS', 'Transfer of 2500.00 completed successfully',    '2026-11-27 13:50:00.000000'),
('TXN-SEED-012', 'WITHDRAWAL', 'SUCCESS', 'Withdrawal of 10000.00 completed successfully', '2026-11-27 17:15:00.000000'),
('TXN-SEED-013', 'DEPOSIT',    'SUCCESS', 'Deposit of 18000.00 completed successfully',    '2026-11-28 09:30:00.000000'),
('TXN-SEED-014', 'TRANSFER',   'SUCCESS', 'Transfer of 7500.00 completed successfully',    '2026-11-28 11:45:00.000000'),
('TXN-SEED-015', 'WITHDRAWAL', 'SUCCESS', 'Withdrawal of 2000.00 completed successfully',  '2026-11-28 16:00:00.000000'),
('TXN-FAIL-101', 'TRANSFER',   'FAILED',  'Insufficient balance',                          '2026-11-27 14:10:00.000000'),
('TXN-FAIL-102', 'WITHDRAWAL', 'FAILED',  'Insufficient balance',                          '2026-11-27 15:20:00.000000'),
('TXN-FAIL-103', 'TRANSFER',   'FAILED',  'Both accounts must be ACTIVE',                  '2026-11-28 10:15:00.000000'),
('TXN-FAIL-104', 'TRANSFER',   'FAILED',  'Account not found',                             '2026-11-28 12:00:00.000000'),
('TXN-FAIL-105', 'DEPOSIT',    'FAILED',  'Deposit amount must be greater than zero',      '2026-11-28 13:30:00.000000');

-- -----------------------------------------------------------------------------
-- 5. Seed Failed Transactions for Investigation Reports
-- -----------------------------------------------------------------------------
INSERT INTO failed_transaction (
    transaction_id, action, source_account_number, destination_account_number, error_category, reason, created_at
) VALUES
('TXN-FAIL-101', 'TRANSFER',   'ACC1002', 'ACC2001', 'INSUFFICIENT_BALANCE', 'Insufficient balance',                     '2026-11-27 14:10:00.000000'),
('TXN-FAIL-102', 'WITHDRAWAL', 'ACC5002', NULL,      'INSUFFICIENT_BALANCE', 'Insufficient balance',                     '2026-11-27 15:20:00.000000'),
('TXN-FAIL-103', 'TRANSFER',   'ACC3002', 'ACC1001', 'ACCOUNT_INACTIVE',     'Both accounts must be ACTIVE',             '2026-11-28 10:15:00.000000'),
('TXN-FAIL-104', 'TRANSFER',   'ACC1001', 'ACC9999', 'ACCOUNT_NOT_FOUND',    'Account not found',                        '2026-11-28 12:00:00.000000'),
('TXN-FAIL-105', 'DEPOSIT',    NULL,      'ACC4001', 'VALIDATION_ERROR',     'Deposit amount must be greater than zero', '2026-11-28 13:30:00.000000');
