# Evidence 01 — Mandatory Concurrent Withdrawal Scenario (`₹10,000` → `₹7,000` & `₹5,000`)

- **Auto-Generated Timestamp:** `2026-12-02 19:33:55.973`
- **Test Class:** `com.banking.banking_system.concurrency.TransactionConcurrencyTest#testConcurrentWithdrawals`
- **Account Tested:** `WD10K_1466B0` (Opening Balance: `₹10,000.00`)
- **Concurrency Primitive:** `Executors.newFixedThreadPool(2)` + `CountDownLatch` simultaneous release + `SELECT ... FOR UPDATE`
- **Invariant Verified:** **Both withdrawals MUST NOT succeed; final balance must be `>= ₹0.00`**
- **Overall Result:** `PASS`

---

## Measured Execution Outcomes

| Participant | Requested Operation | Outcome | Thread Duration | Details |
| :--- | :--- | :-: | :-: | :--- |
| **Thread A** | Withdraw `₹7,000.00` | `SUCCESS` | `16 ms` | Acquired row lock first; debited ₹7,000.00 |
| **Thread B** | Withdraw `₹5,000.00` | `FAILED (INSUFFICIENT_BALANCE)` | `27 ms` | Saw post-commit balance ₹3,000.00 < ₹5,000.00; rolled back |

| Summary Metric | Measured Value |
| :--- | :--- |
| **Opening Balance** | `₹10,000.00` |
| **Successful Withdrawals** | `1 / 2` |
| **Rejected Withdrawals** | `1 / 2` (`InsufficientBalanceException` + persisted in `failed_transaction`) |
| **Final Account Balance** | **`₹3000.00`** (`>= ₹0.00` invariant preserved) |
| **Total Wall-Clock Execution Time** | `28 ms` |

---

## Sequence Diagram — Pessimistic Row-Level Serialization
```mermaid
sequenceDiagram
    participant TA as Thread A (Withdraw ₹7,000)
    participant TB as Thread B (Withdraw ₹5,000)
    participant AS as AccountService (@Transactional)
    participant DB as MySQL InnoDB (Balance = ₹10,000)

    par Simultaneous Arrival via CountDownLatch
        TA->>AS: withdrawMoney(WD10K_1466B0, ₹7,000)
        TB->>AS: withdrawMoney(WD10K_1466B0, ₹5,000)
    end
    AS->>DB: SELECT * FROM account WHERE account_number = 'WD10K_1466B0' FOR UPDATE
    DB-->>TA: Exclusive Row Lock Granted (Sees ₹10,000)
    Note over TB,DB: Thread B blocks on row lock until Thread A commits
    TA->>DB: Balance ₹10,000 -> ₹3,000 + INSERT transaction + INSERT audit + COMMIT
    DB-->>TB: Row Lock Granted (Sees Fresh Committed Balance ₹3,000)
    TB->>AS: ₹3,000 < ₹5,000 -> Throws InsufficientBalanceException (ROLLBACK)
    AS->>DB: REQUIRES_NEW -> Persist FAILED audit & failed_transaction (INSUFFICIENT_BALANCE)
```
