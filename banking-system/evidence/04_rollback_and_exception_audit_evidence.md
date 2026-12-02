# Evidence 04 — Atomic Rollback, Custom Exceptions & `REQUIRES_NEW` Failure Audit

- **Auto-Generated Timestamp:** `2026-12-02 19:33:55.920`
- **Test Class:** `com.banking.banking_system.concurrency.TransactionConcurrencyTest#testAtomicRollbackAndFailureAuditEvidence`
- **Total Execution Time:** `142 ms`
- **Overall Result:** `PASS` (Zero partial debits; 100% of failure audits persisted outside rolled-back transactions)

---

## Rollback & Custom Exception Matrix

| Scenario | Transaction ID | Custom Exception Thrown | Main Ledger Row | Account Balances After Failure | `failed_transaction.error_category` |
| :--- | :--- | :--- | :-: | :--- | :--- |
| **1. Insufficient Balance** (`₹9,999` from `₹2,000`) | `RB_TX_INS_287D32` | `InsufficientBalanceException` | `0` (Rolled back) | `₹2000.00` (Untouched) | `INSUFFICIENT_BALANCE` |
| **2. Inactive Account** (`status = INACTIVE`) | `RB_TX_INA_287D32` | `InvalidTransactionException` | `0` (Rolled back) | `₹2000.00` / `₹5000.00` (Untouched) | `ACCOUNT_INACTIVE` |
| **3. Non-Existent Account** (`NON_EXISTENT_287D32`) | `RB_TX_NF_287D32` | `AccountNotFoundException` | `0` (Rolled back) | `₹2000.00` (Untouched) | `ACCOUNT_NOT_FOUND` |

---

## Rollback & Independent Audit Architecture
```mermaid
flowchart LR
    A["Incoming Transfer / Withdrawal"] --> B["@Transactional(rollbackFor = Exception.class)"]
    B --> C{"Validation & Balance Check Under FOR UPDATE Lock"}
    C -- "Valid" --> D["Debit + Credit + INSERT transactions + INSERT audit"]
    D --> E["COMMIT (Visible Success)"]
    C -- "Throws Custom Exception" --> F["ROLLBACK Monetary Changes"]
    F --> G["TransactionAuditService (@Transactional REQUIRES_NEW)"]
    G --> H["COMMIT transaction_audit (FAILED) + failed_transaction (errorCategory)"]
```
