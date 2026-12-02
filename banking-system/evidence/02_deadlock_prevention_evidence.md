# Evidence 02 — Deadlock Prevention & Deterministic Lock Ordering

- **Auto-Generated Timestamp:** `2026-12-02 19:33:56.310`
- **Test Class:** `com.banking.banking_system.concurrency.TransactionConcurrencyTest#testOppositeDirectionTransfers`
- **Locking Strategy:** Pessimistic Write (`SELECT ... FOR UPDATE`) in **Deterministic Ascending Account Number Order** (`min(from, to)` → `max(from, to)`)
- **Overall Result:** `PASS` (`0` Deadlocks across simultaneous `A → B` and `B → A` transfers)

---

## Part A: Simultaneous Opposite-Direction Pair (`A → B` ₹1,000 & `B → A` ₹500)
| Metric | Measured Value |
| :--- | :--- |
| **Account A (`DEAD1_B122FF`)** | Opening: `₹10,000.00` → Closing: `₹9,500.00` |
| **Account B (`DEAD2_B122FF`)** | Opening: `₹5,000.00` → Closing: `₹5,500.00` |
| **Execution Time** | `27 ms` |
| **Deadlocks Observed** | `0` |

## Part B: 20-Thread Bidirectional Contention Burst (`10 × A→B` + `10 × B→A` @ ₹100)
| Metric | Measured Value |
| :--- | :--- |
| **Concurrent Threads** | `20` (`CountDownLatch` synchronized start) |
| **Successful Transfers** | `20 / 20` (`100%`) |
| **Deadlocks / Rollbacks** | `0` |
| **Execution Time** | `275 ms` |
| **Conservation of Money** | `₹9500.00 + ₹5500.00 = ₹15000.00` (Exact match with initial `₹15,000.00`) |

---

## Sequence Diagram — Why Circular-Wait Deadlock Cannot Occur
```mermaid
sequenceDiagram
    participant TA as Thread 1 (DEAD1 -> DEAD2, ₹1,000)
    participant TB as Thread 2 (DEAD2 -> DEAD1, ₹500)
    participant DB as MySQL InnoDB Row Locks

    Note over TA,TB: Both threads sort account numbers lexicographically: DEAD1 < DEAD2
    par Both Request Lower Account First (DEAD1)
        TA->>DB: SELECT * FROM account WHERE account_number = 'DEAD1' FOR UPDATE
        TB->>DB: SELECT * FROM account WHERE account_number = 'DEAD1' FOR UPDATE
    end
    DB-->>TA: Lock Granted on DEAD1
    Note over TB,DB: Thread 2 waits cleanly on DEAD1 (holds 0 locks -> no cycle!)
    TA->>DB: SELECT * FROM account WHERE account_number = 'DEAD2' FOR UPDATE
    DB-->>TA: Lock Granted on DEAD2
    TA->>DB: Debit DEAD1 (-₹1000), Credit DEAD2 (+₹1000), Audit + COMMIT
    DB-->>TB: Lock Granted on DEAD1, then DEAD2
    TB->>DB: Debit DEAD2 (-₹500), Credit DEAD1 (+₹500), Audit + COMMIT
```
