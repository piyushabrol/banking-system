-- =============================================================================
-- Banking Transaction Processing System - Transactional SQL Demonstration
-- Demonstrates explicit transaction boundaries, deterministic row-level locking
-- (SELECT ... FOR UPDATE), safe guarded monetary updates, and rollback safety.
-- =============================================================================

USE banking_db;

-- -----------------------------------------------------------------------------
-- SCENARIO 1: Atomic Transfer in Pure SQL (ACC1001 -> ACC2001 for 2500.00)
-- -----------------------------------------------------------------------------
SET @tx_id = 'TXN-SQL-DEMO-001';
SET @from_acc = 'ACC1001';
SET @to_acc = 'ACC2001';
SET @transfer_amount = 2500.00;

START TRANSACTION;

-- Step 1: Lock both account rows in deterministic ascending account_number order
-- to eliminate circular wait deadlocks between concurrent opposite-direction transfers.
SELECT id, account_number, balance, status
FROM account
WHERE account_number IN (@from_acc, @to_acc)
ORDER BY account_number ASC
FOR UPDATE;

-- Step 2: Check idempotency after acquiring account locks
SELECT id, transaction_id, status
FROM transactions
WHERE transaction_id = @tx_id;

-- Step 3: Guarded debit (prevents negative balance and enforces ACTIVE status)
UPDATE account
SET balance = balance - @transfer_amount
WHERE account_number = @from_acc
  AND status = 'ACTIVE'
  AND balance >= @transfer_amount;

-- Verify ROW_COUNT() = 1 in application/stored-proc control flow before crediting.

-- Step 4: Guarded credit on destination account
UPDATE account
SET balance = balance + @transfer_amount
WHERE account_number = @to_acc
  AND status = 'ACTIVE';

-- Step 5: Insert immutable ledger row and audit trail in the same transaction
INSERT INTO transactions (
    transaction_id, source_account_id, destination_account_id, amount, type, status, created_at
)
SELECT
    @tx_id,
    src.id,
    dst.id,
    @transfer_amount,
    'TRANSFER',
    'SUCCESS',
    NOW(6)
FROM account src
CROSS JOIN account dst
WHERE src.account_number = @from_acc
  AND dst.account_number = @to_acc;

INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
VALUES (@tx_id, 'TRANSFER', 'SUCCESS', CONCAT('SQL transfer of ', @transfer_amount, ' completed successfully'), NOW(6));

COMMIT;

-- Verify updated balances and committed ledger entry
SELECT account_number, balance FROM account WHERE account_number IN (@from_acc, @to_acc) ORDER BY account_number;
SELECT transaction_id, amount, type, status, created_at FROM transactions WHERE transaction_id = @tx_id;

-- -----------------------------------------------------------------------------
-- SCENARIO 2: Stored Procedure with Automatic ROLLBACK + Failure Persistence
-- Demonstrates SQL handler rolling back monetary updates on constraint/insufficient
-- balance errors while still recording the failure for auditability.
-- -----------------------------------------------------------------------------
DROP PROCEDURE IF EXISTS sp_safe_transfer;

DELIMITER $$

CREATE PROCEDURE sp_safe_transfer(
    IN p_transaction_id VARCHAR(50),
    IN p_from_account VARCHAR(20),
    IN p_to_account VARCHAR(20),
    IN p_amount DECIMAL(15, 2)
)
BEGIN
    DECLARE v_from_id BIGINT;
    DECLARE v_to_id BIGINT;
    DECLARE v_from_balance DECIMAL(15, 2);
    DECLARE v_from_status VARCHAR(20);
    DECLARE v_to_status VARCHAR(20);
    DECLARE v_existing_count INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
        VALUES (p_transaction_id, 'TRANSFER', 'FAILED', 'SQL transaction rolled back due to database error', NOW(6));
        INSERT INTO failed_transaction (transaction_id, action, source_account_number, destination_account_number, error_category, reason, created_at)
        VALUES (p_transaction_id, 'TRANSFER', p_from_account, p_to_account, 'SQL_EXCEPTION', 'SQL transaction rolled back due to database error', NOW(6));
        RESIGNAL;
    END;

    IF p_amount IS NULL OR p_amount <= 0 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Transfer amount must be greater than zero';
    END IF;

    IF p_from_account = p_to_account THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Cannot transfer money to the same account';
    END IF;

    START TRANSACTION;

    -- Deterministic lock ordering
    IF p_from_account < p_to_account THEN
        SELECT id, balance, status INTO v_from_id, v_from_balance, v_from_status
        FROM account WHERE account_number = p_from_account FOR UPDATE;

        SELECT id, status INTO v_to_id, v_to_status
        FROM account WHERE account_number = p_to_account FOR UPDATE;
    ELSE
        SELECT id, status INTO v_to_id, v_to_status
        FROM account WHERE account_number = p_to_account FOR UPDATE;

        SELECT id, balance, status INTO v_from_id, v_from_balance, v_from_status
        FROM account WHERE account_number = p_from_account FOR UPDATE;
    END IF;

    -- Idempotency check
    SELECT COUNT(*) INTO v_existing_count
    FROM transactions WHERE transaction_id = p_transaction_id;

    IF v_existing_count > 0 THEN
        COMMIT;
    ELSE
        IF v_from_id IS NULL OR v_to_id IS NULL THEN
            ROLLBACK;
            INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
            VALUES (p_transaction_id, 'TRANSFER', 'FAILED', 'Account not found', NOW(6));
            INSERT INTO failed_transaction (transaction_id, action, source_account_number, destination_account_number, error_category, reason, created_at)
            VALUES (p_transaction_id, 'TRANSFER', p_from_account, p_to_account, 'ACCOUNT_NOT_FOUND', 'Account not found', NOW(6));
        ELSEIF v_from_status <> 'ACTIVE' OR v_to_status <> 'ACTIVE' THEN
            ROLLBACK;
            INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
            VALUES (p_transaction_id, 'TRANSFER', 'FAILED', 'Both accounts must be ACTIVE', NOW(6));
            INSERT INTO failed_transaction (transaction_id, action, source_account_number, destination_account_number, error_category, reason, created_at)
            VALUES (p_transaction_id, 'TRANSFER', p_from_account, p_to_account, 'ACCOUNT_INACTIVE', 'Both accounts must be ACTIVE', NOW(6));
        ELSEIF v_from_balance < p_amount THEN
            ROLLBACK;
            INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
            VALUES (p_transaction_id, 'TRANSFER', 'FAILED', 'Insufficient balance', NOW(6));
            INSERT INTO failed_transaction (transaction_id, action, source_account_number, destination_account_number, error_category, reason, created_at)
            VALUES (p_transaction_id, 'TRANSFER', p_from_account, p_to_account, 'INSUFFICIENT_BALANCE', 'Insufficient balance', NOW(6));
        ELSE
            UPDATE account SET balance = balance - p_amount WHERE id = v_from_id;
            UPDATE account SET balance = balance + p_amount WHERE id = v_to_id;

            INSERT INTO transactions (
                transaction_id, source_account_id, destination_account_id, amount, type, status, created_at
            ) VALUES (
                p_transaction_id, v_from_id, v_to_id, p_amount, 'TRANSFER', 'SUCCESS', NOW(6)
            );

            INSERT INTO transaction_audit (transaction_id, action, status, reason, timestamp)
            VALUES (p_transaction_id, 'TRANSFER', 'SUCCESS', CONCAT('Transfer of ', p_amount, ' completed successfully'), NOW(6));

            COMMIT;
        END IF;
    END IF;
END$$

DELIMITER ;

-- Demonstrate both a rollback (insufficient funds) and a valid transfer via stored procedure:
CALL sp_safe_transfer('TXN-SQL-PROC-FAIL', 'ACC1002', 'ACC2001', 999999.00);
CALL sp_safe_transfer('TXN-SQL-PROC-OK',   'ACC1001', 'ACC2001', 1000.00);

SELECT transaction_id, action, error_category, reason FROM failed_transaction WHERE transaction_id = 'TXN-SQL-PROC-FAIL';
SELECT transaction_id, amount, status FROM transactions WHERE transaction_id = 'TXN-SQL-PROC-OK';
