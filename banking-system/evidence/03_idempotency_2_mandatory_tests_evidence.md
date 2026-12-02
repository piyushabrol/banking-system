# Evidence 03 — Idempotency Verification (2 Mandatory Test Cases)

- **Auto-Generated Timestamp:** `2026-12-02 19:33:55.760`
- **Test Class:** `com.banking.banking_system.concurrency.TransactionConcurrencyTest#testConcurrentTransfers`
- **Database Guard:** `UNIQUE (transaction_id)` (`uk_transactions_transaction_id`) + Post-Lock `findByTransactionId` check
- **Overall Result:** `PASS` (Zero duplicate financial impact across both sequential and concurrent replays)

---

## Mandatory Test Case 1: Sequential Replay of Duplicate `transactionId`
| Metric | Measured Value |
| :--- | :--- |
| **Transaction ID** | `SEQ_DUP_TXN_021A39` |
| **Replays Submitted** | `3` back-to-back calls (`₹1,500.00` each) |
| **Execution Time** | `38 ms` |
| **Source Account (`SEQ1_021A39`)** | Opening: `₹10,000.00` → Closing: `₹8500.00` (Debited **once**) |
| **Destination Account (`SEQ2_021A39`)** | Opening: `₹5,000.00` → Closing: `₹6500.00` (Credited **once**) |
| **Returned Ledger Row ID** | Same immutable `id = 5` across all 3 invocations |

---

## Mandatory Test Case 2: 10-Thread Simultaneous Burst with Same `transactionId`
| Metric | Measured Value |
| :--- | :--- |
| **Transaction ID** | `CONCURRENT_TXN_021A39` |
| **Concurrent Worker Threads** | `10` threads released together via `CountDownLatch` |
| **Execution Time** | `76 ms` |
| **Source Account (`TEST1_021A39`)** | Opening: `₹10,000.00` → Closing: `₹9000.00` (Expected: `₹9,000.00`) |
| **Destination Account (`TEST2_021A39`)** | Opening: `₹5,000.00` → Closing: `₹6000.00` (Expected: `₹6,000.00`) |
| **Ledger Rows Inserted** | `1` (`SUCCESS`) |

---

## Sequence Diagram — Post-Lock Idempotency Under Concurrency
```mermaid
sequenceDiagram
    participant T1 as Thread 1 (Winner)
    participant T2 as Threads 2..10 (Duplicates)
    participant TS as TransactionService
    participant DB as MySQL InnoDB (Row Lock + UNIQUE)

    par Simultaneous Request (Same transactionId)
        T1->>TS: transferMoney(CONCURRENT_TXN, ₹1,000)
        T2->>TS: transferMoney(CONCURRENT_TXN, ₹1,000)
    end
    TS->>DB: SELECT account FOR UPDATE (Sorted Order)
    DB-->>T1: Lock Granted
    Note over T2,DB: Threads 2..10 block waiting on account row lock
    T1->>DB: SELECT * FROM transactions WHERE transaction_id = ? (Empty)
    T1->>DB: UPDATE balances (-₹1,000 / +₹1,000) + INSERT transaction + COMMIT
    DB-->>T2: Lock Released to Next Thread
    T2->>DB: SELECT * FROM transactions WHERE transaction_id = ? (Found!)
    DB-->>T2: Return Existing Committed Transaction (0 Second Debit!)
```
