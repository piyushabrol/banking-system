# System Architecture & Transaction Lifecycle Diagrams

> **GitHub Tip:** GitHub renders the Mermaid diagrams below automatically. Raw Mermaid source is also available in [`architecture_diagram.mmd`](./architecture_diagram.mmd).

## 1. Layered System Architecture
```mermaid
flowchart TB
    subgraph Channels["1. Multi-Channel Input Layer"]
        UI["React 19 Web Portal (Customer & Admin)"]
        SIM["Multi-Threaded Workload Simulator (ExecutorService: 1 / 5 / 10 / 20 Workers)"]
    end

    subgraph Security["2. API & Security Layer (Spring Boot 4.2)"]
        JWT["JwtAuthInterceptor + BCrypt Auth"]
        CTRL["REST Controllers (Auth, Customer, Account, Transaction, Report)"]
        GEH["GlobalExceptionHandler (400 / 401 / 403 / 404 / 409 / 500)"]
    end

    subgraph Engine["3. Core Transaction Engine (@Transactional)"]
        AS["AccountService (Deposit / Withdraw / Status)"]
        TS["TransactionService (Atomic Transfer + Sorted Lock Order + Idempotency)"]
        TAS["TransactionAuditService (@Transactional Propagation.REQUIRES_NEW)"]
    end

    subgraph CrossCutting["Cross-Cutting Observability"]
        LOG["StructuredLogger + Logback JSON (logs/banking-system.log)"]
    end

    subgraph DataLayer["4. Data Access & MySQL 8.0 InnoDB"]
        REPO["Spring Data JPA Repositories + JdbcTemplate (5 SQL Reports)"]
        DB[("MySQL 8.0 InnoDB\ncustomer | account | transactions\ntransaction_audit | failed_transaction")]
    end

    UI --> JWT
    JWT --> CTRL
    CTRL --> AS
    CTRL --> TS
    SIM --> TS
    AS --> REPO
    TS --> REPO
    AS -. "On Success / Rollback" .-> TAS
    TS -. "On Success / Rollback" .-> TAS
    TAS --> REPO
    REPO --> DB
    AS -.-> LOG
    TS -.-> LOG
    GEH -.-> LOG
```

---

## 2. Safe Transaction Processing Lifecycle
```mermaid
flowchart LR
    S1["1. Receive Request"] --> S2["2. Pre-Validate Inputs\n(Amount > 0, Distinct Accounts)"]
    S2 --> S3["3. Begin @Transactional\n+ Sorted SELECT FOR UPDATE"]
    S3 --> S4["4. Check Idempotency\n(transaction_id under lock)"]
    S4 -- "Already Exists" --> S7["Return Existing Transaction\n(No Second Debit)"]
    S4 -- "New Transaction" --> S5["5. Check ACTIVE Status\n& Sufficient Balance"]
    S5 -- "Valid" --> S6["6. Debit + Credit + Ledger\n+ Audit + COMMIT"]
    S6 --> S8["7. Respond 200 OK"]
    S5 -- "Invalid / Insufficient" --> R1["ROLLBACK Monetary Changes"]
    R1 --> R2["REQUIRES_NEW: Persist\ntransaction_audit & failed_transaction"]
    R2 --> R3["Structured WARN/ERROR Log\n+ Custom Exception"]
```
