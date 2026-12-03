# Multi-Threaded Banking Transaction Processing System

**Student:** Piyush Abrol  |  **UID:** 2311981377

A high-concurrency, ACID-compliant **Java 17 + Spring Boot + MySQL 8** banking transaction engine built to process high-volume multi-channel operations (`DEPOSIT`, `WITHDRAWAL`, `TRANSFER`) with **zero balance corruption**, **deterministic deadlock prevention**, **dual-layer idempotency**, **decoupled failure auditability**, **JSON structured logging**, **5 analytical SQL reports**, and a **JWT-secured React Web Portal**.

---

## Table of Contents
1. [Architecture Diagram](#1-architecture-diagram)
2. [5-Table Normalized ER Diagram](#2-5-table-normalized-er-diagram)
3. [Technology Stack](#3-technology-stack)
4. [Prerequisites & Clean Setup Guide](#4-prerequisites--clean-setup-guide)
5. [Running Automated Tests & Auto-Generating `evidence/`](#5-running-automated-tests--auto-generating-evidence)
6. [Short Design Note (Transactions, Locking, Idempotency, Indexes)](#6-short-design-note-transactions-locking-idempotency-indexes)
7. [Measured 50,000-Transaction Performance Benchmark (`1 / 5 / 10 / 20` Workers)](#7-measured-50000-transaction-performance-benchmark-1--5--10--20-workers)
8. [Sample Structured JSON Logs](#8-sample-structured-json-logs)
9. [SQL Deliverables & 5 Mandatory Reports](#9-sql-deliverables--5-mandatory-reports)
10. [Repository Structure & Deliverables Map](#10-repository-structure--deliverables-map)

---

## 1. Architecture Diagram

*(Standalone diagram files: [`evidence/ARCHITECTURE_DIAGRAM.md`](./evidence/ARCHITECTURE_DIAGRAM.md) and raw Mermaid [`evidence/architecture_diagram.mmd`](./evidence/architecture_diagram.mmd))*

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

## 2. 5-Table Normalized ER Diagram

*(Standalone diagram files: [`evidence/ER_DIAGRAM.md`](./evidence/ER_DIAGRAM.md) and raw Mermaid [`evidence/er_diagram.mmd`](./evidence/er_diagram.mmd))*

```mermaid
erDiagram
    CUSTOMER ||--o{ ACCOUNT : "owns (1:N)"
    ACCOUNT ||--o{ TRANSACTIONS : "debited as source (0:N)"
    ACCOUNT ||--o{ TRANSACTIONS : "credited as destination (0:N)"
    TRANSACTIONS ||--o{ TRANSACTION_AUDIT : "logged via transaction_id"
    TRANSACTIONS |o--o{ FAILED_TRANSACTION : "investigated on rollback"

    CUSTOMER {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 name "NOT NULL, CHECK len(trim(name)) > 0"
        VARCHAR_255 email UK "NOT NULL, UNIQUE (uk_customer_email)"
        VARCHAR_100 password_hash "NULLABLE (BCrypt hash)"
        DATETIME_6 created_at "NOT NULL, DEFAULT CURRENT_TIMESTAMP(6)"
    }

    ACCOUNT {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_20 account_number UK "NOT NULL, UNIQUE (uk_account_number)"
        DECIMAL_15_2 balance "NOT NULL, CHECK (balance >= 0.00)"
        VARCHAR_20 status "NOT NULL, CHECK IN ('ACTIVE','INACTIVE')"
        BIGINT customer_id FK "NOT NULL -> customer(id)"
        DATETIME_6 created_at "NOT NULL, DEFAULT CURRENT_TIMESTAMP(6)"
    }

    TRANSACTIONS {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_50 transaction_id UK "NOT NULL, UNIQUE (uk_transactions_transaction_id)"
        BIGINT source_account_id FK "NULLABLE -> account(id)"
        BIGINT destination_account_id FK "NULLABLE -> account(id)"
        DECIMAL_15_2 amount "NOT NULL, CHECK (amount > 0.00)"
        VARCHAR_20 type "NOT NULL, CHECK IN ('DEPOSIT','WITHDRAWAL','TRANSFER')"
        VARCHAR_20 status "NOT NULL, CHECK IN ('PENDING','SUCCESS','FAILED','REJECTED')"
        VARCHAR_255 failure_reason "NULLABLE"
        DATETIME_6 created_at "NOT NULL"
    }

    TRANSACTION_AUDIT {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 transaction_id "NULLABLE (Preserved via REQUIRES_NEW)"
        VARCHAR_30 action "NOT NULL"
        VARCHAR_20 status "NOT NULL, CHECK IN ('SUCCESS','FAILED','REJECTED')"
        VARCHAR_500 reason "NOT NULL"
        DATETIME_6 timestamp "NOT NULL"
    }

    FAILED_TRANSACTION {
        BIGINT id PK "AUTO_INCREMENT"
        VARCHAR_100 transaction_id "NULLABLE (Preserved via REQUIRES_NEW)"
        VARCHAR_30 action "NOT NULL"
        VARCHAR_20 source_account_number "NULLABLE"
        VARCHAR_20 destination_account_number "NULLABLE"
        VARCHAR_50 error_category "NOT NULL"
        VARCHAR_500 reason "NOT NULL"
        DATETIME_6 created_at "NOT NULL"
    }
```

---

## 3. Technology Stack

| Layer | Technology |
| :--- | :--- |
| **Language & Build** | Java 17 LTS, Maven Wrapper (`mvnw` / `mvnw.cmd`) |
| **Application Framework** | Spring Boot 4.2.0, Spring Web MVC, Spring Validation |
| **Persistence & SQL** | Spring Data JPA (Hibernate 7.4), `JdbcTemplate`, MySQL 8.0 (InnoDB) |
| **Concurrency** | `ExecutorService`, `Executors.newFixedThreadPool`, `CountDownLatch`, `Callable` / `Future`, `AtomicInteger` |
| **Security (Bonus)** | Stateless JWT (`jjwt 0.12.6`) + Spring Security `BCryptPasswordEncoder` |
| **Observability** | SLF4J + Logback custom JSON formatter (`logs/banking-system.log`) |
| **Testing** | JUnit 5 (Jupiter), Mockito (`@ExtendWith(MockitoExtension.class)`), Spring `MockMvc` |
| **Frontend UI (Bonus)** | React 19 + Vite 6 (pre-bundled into `src/main/resources/static/`) |

---

## 4. Prerequisites & Clean Setup Guide

### Prerequisites
- **JDK 17+** (`JAVA_HOME` configured)
- **MySQL 8.0+** running locally on port `3306`
- *(Optional, only if modifying React frontend)* **Node.js 18+** & `npm`

### Step 1: Create MySQL Databases & Load Normalized Schema + Seed Data
Open MySQL CLI or Workbench and create the runtime and test databases:
```sql
CREATE DATABASE IF NOT EXISTS banking_db;
CREATE DATABASE IF NOT EXISTS banking_test_db;
```

Load the DDL schema and optional demo seed data (**warning:** `02_seed_data.sql` runs `TRUNCATE` on all 5 tables — use only on a fresh/demo DB):
```powershell
mysql -u root -p < sql/01_schema.sql
mysql -u root -p banking_db < sql/02_seed_data.sql
```

### Step 2: Configure Database Credentials
Verify `spring.datasource.url`, `spring.datasource.username`, and `spring.datasource.password` in:
- [`src/main/resources/application.properties`](./src/main/resources/application.properties) (`banking_db`)
- [`src/test/resources/application.properties`](./src/test/resources/application.properties) (`banking_test_db`)

### Step 3: Start the Application
```powershell
.\mvnw.cmd spring-boot:run
```
Open **`http://localhost:8080`** in your browser:
- **Admin Portal Login:** `admin@corebank.com` / `Admin@123`
- **Seeded Demo Customer Login** *(if `sql/02_seed_data.sql` was loaded)*: `aarav.sharma@bankdemo.com` / `Pass@123` (or register any new customer directly from the Sign-Up tab).

---

## 5. Running Automated Tests & Auto-Generating `evidence/`

Whenever the test or benchmark commands below are executed, `EvidenceWriter` **automatically writes fresh execution timestamps, thread durations, opening/closing balances, and Mermaid charts** into [`evidence/`](./evidence/README.md):

### 1. Run All 28 Unit, Concurrency, Idempotency, Rollback, Logging & API Tests
```powershell
.\mvnw.cmd test
```
**Auto-generates / updates:**
- [`evidence/01_concurrent_withdrawal_evidence.md`](./evidence/01_concurrent_withdrawal_evidence.md) — Mandatory `₹10,000` balance (`₹7,000` vs `₹5,000` simultaneous withdrawals; exactly 1 succeeds, final balance `>= ₹0`)
- [`evidence/02_deadlock_prevention_evidence.md`](./evidence/02_deadlock_prevention_evidence.md) — Bidirectional `A ⇄ B` transfers + 20-thread contention burst (`0` deadlocks)
- [`evidence/03_idempotency_2_mandatory_tests_evidence.md`](./evidence/03_idempotency_2_mandatory_tests_evidence.md) — Both mandatory idempotency tests (sequential `3x` replay + concurrent `10`-thread burst)
- [`evidence/04_rollback_and_exception_audit_evidence.md`](./evidence/04_rollback_and_exception_audit_evidence.md) — Atomic rollback + `REQUIRES_NEW` failure persistence
- [`evidence/06_junit_unit_tests_evidence.md`](./evidence/06_junit_unit_tests_evidence.md) — Isolated JUnit 5 + Mockito unit tests
- [`evidence/07_structured_logging_evidence.md`](./evidence/07_structured_logging_evidence.md) — Live JSON structured log verification

### 2. Run the 50,000-Transaction Multi-Worker Benchmark (`1, 5, 10, 20` Threads)
```powershell
.\mvnw.cmd -Dtest=TransactionPerformanceBenchmark test
```
**Auto-generates / updates:**
- [`evidence/05_performance_50000_transactions_evidence.md`](./evidence/05_performance_50000_transactions_evidence.md) — Full `50,000 × 4` (`200,000` transfers) benchmark comparison table, Mermaid bar charts, and bottleneck analysis.

---

## 6. Short Design Note (Transactions, Locking, Idempotency, Indexes)

### 6.1 Explicit Transaction Boundaries & Rollback Safety
All monetary operations (`depositMoney`, `withdrawMoney`, `transferMoney`) execute inside `@Transactional(rollbackFor = Exception.class)`. A visible `"SUCCESS"` response is returned **only** after balance updates, the immutable `transactions` row, and the `SUCCESS` `transaction_audit` row commit atomically together. If any validation or runtime failure occurs, all monetary mutations roll back completely while `TransactionAuditService` persists `FAILED` rows into `transaction_audit` and `failed_transaction` via `@Transactional(propagation = Propagation.REQUIRES_NEW)`.

### 6.2 Why Pessimistic Locking (`SELECT ... FOR UPDATE`) + Deterministic Ordering
- **Why Pessimistic over Optimistic:** Banking workloads frequently experience concurrent requests on the same hot accounts (payroll, merchant settlements, simultaneous ATM/mobile withdrawals). Optimistic `@Version` locking triggers expensive retry storms under contention, whereas InnoDB row-level `PESSIMISTIC_WRITE` (`SELECT ... FOR UPDATE` on `uk_account_number`) cleanly serializes conflicting writers at the row level so waiting threads read the exact post-commit balance.
- **Deadlock Elimination:** For account-to-account transfers between `from` and `to`, `TransactionService` sorts the two account numbers lexicographically (`first = min(from, to)`, `second = max(from, to)`) before acquiring locks. Because opposite-direction transfers (`A -> B` and `B -> A`) always request `A` before `B`, Coffman's circular-wait condition is impossible (`0` deadlocks across 200,000+ concurrent transfers).

### 6.3 Dual-Layer Idempotency Under `REPEATABLE-READ`
1. **Post-Lock Application Check:** After acquiring the sorted account row locks, `TransactionService` calls `transactionRepository.findByTransactionId(transactionId)`. Performing this check *after* acquiring account locks (rather than before) prevents MySQL `REPEATABLE-READ` from freezing an early MVCC snapshot before a concurrent winner thread commits, and avoids InnoDB gap-lock deadlocks on non-existent `transaction_id` keys.
2. **Database Uniqueness Guard:** `CONSTRAINT uk_transactions_transaction_id UNIQUE (transaction_id)` guarantees at the storage engine level that duplicate ledger rows can never be inserted.

### 6.4 Workload-Justified Index Choices
- `uk_account_number (account_number)`: Enables `type = const` single-row `FOR UPDATE` locking without locking adjacent rows.
- `uk_transactions_transaction_id (transaction_id)`: Sub-millisecond `O(log N)` idempotency lookup even at 200k+ rows.
- `idx_tx_source_created (source_account_id, created_at)` & `idx_tx_dest_created (destination_account_id, created_at)`: Power account ledger history, Top 10 Accounts by Volume (`UNION ALL`), and `> N` transactions reports.
- `idx_tx_status_type_created (status, type, created_at)`: Accelerates Report #3 (Daily Transaction Volume by Type).
- `idx_failed_tx_error_category (error_category)`: Accelerates Report #2 (Failed Transactions Grouped by Reason).

---

## 7. Measured 50,000-Transaction Performance Benchmark (`1 / 5 / 10 / 20` Workers)

Full auto-captured report: [`evidence/05_performance_50000_transactions_evidence.md`](./evidence/05_performance_50000_transactions_evidence.md)

| Workers | Workload | Successful | Failed | Total Time | Throughput (TPS) | Avg Latency | Speedup vs 1W |
| :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: |
| **1** | `50,000` | `50,000` | `0` | `208,727 ms` (`208.73 s`) | **`239.55 TPS`** | `4.161 ms` | `1.00x` |
| **5** | `50,000` | `50,000` | `0` | `74,036 ms` (`74.04 s`) | **`675.35 TPS`** | `7.392 ms` | `2.82x` |
| **10** | `50,000` | `50,000` | `0` | `59,053 ms` (`59.05 s`) | **`846.69 TPS`** | `11.801 ms` | `3.53x` |
| **20** | `50,000` | `50,000` | `0` | `58,076 ms` (`58.08 s`) | **`860.93 TPS`** | `23.223 ms` | `3.59x` |

**Why Throughput Plateaus Beyond 10–20 Threads (Diminishing Returns):**
1. **HikariCP Connection Pool Limit (`10` default connections):** Moving from `1 -> 5 -> 10` threads utilizes all 10 JDBC connections (`3.53x` speedup). At `20` threads, 10 threads queue waiting for a free connection, doubling average latency (`11.80 ms -> 23.22 ms`) for only a `1.7%` TPS gain.
2. **Pessimistic Row-Lock Contention (`FOR UPDATE`):** Locking 2 out of 100 accounts per transfer increases lock wait queueing at 20 concurrent threads.
3. **InnoDB Durable Commit Flush & Context Switching:** Each transfer executes 2 locked reads, 1 idempotency check, 2 account updates, 2 inserts, and redo-log fsync I/O.

---

## 8. Sample Structured JSON Logs

Written continuously to `logs/banking-system.log` (see [`evidence/07_structured_logging_evidence.md`](./evidence/07_structured_logging_evidence.md)):
```json
{"timestamp":"2026-12-02T19:33:58.8393042","level":"INFO","transactionId":"WEB_TX_868340bd","account":"WEB1_868340bd->WEB2_868340bd","sourceAccount":"WEB1_868340bd","destinationAccount":"WEB2_868340bd","thread":"main","operation":"TRANSFER","result":"SUCCESS","durationMs":21,"logger":"com.banking.banking_system.service.TransactionService","message":"Transfer completed successfully for transaction WEB_TX_868340bd"}
{"timestamp":"2026-12-02T09:48:33.0951902","level":"WARN","account":"WEB2_cadde0bc","thread":"main","operation":"WITHDRAWAL","result":"FAILED","durationMs":5,"errorCategory":"INSUFFICIENT_BALANCE","exceptionType":"InsufficientBalanceException","logger":"com.banking.banking_system.service.AccountService","message":"Withdrawal operation failed: Insufficient balance"}
```

---

## 9. SQL Deliverables & 5 Mandatory Reports

All standalone SQL scripts are under [`sql/`](./sql/) and verified in [`evidence/08_sql_reports_and_explain_evidence.md`](./evidence/08_sql_reports_and_explain_evidence.md):
- [`sql/01_schema.sql`](./sql/01_schema.sql) — Normalized 5-table DDL with PKs, FKs, `CHECK`, `UNIQUE`, and justified indexes
- [`sql/02_seed_data.sql`](./sql/02_seed_data.sql) — Repeatable seed data (with BCrypt `Pass@123` customer hashes)
- [`sql/03_reports.sql`](./sql/03_reports.sql) — All 5 required analytical SQL queries:
  1. Top 10 accounts by transaction volume
  2. Failed transactions grouped by reason
  3. Daily transaction amount by transaction type
  4. Accounts with more than `N` transactions
  5. Complete transaction history for a customer
- [`sql/04_transactional_sql.sql`](./sql/04_transactional_sql.sql) — Explicit `START TRANSACTION ... FOR UPDATE` + stored procedure `sp_safe_transfer`
- [`sql/05_explain_analysis.sql`](./sql/05_explain_analysis.sql) — `EXPLAIN` & `EXPLAIN ANALYZE` plans and observations

---

## 10. Repository Structure & Deliverables Map

```text
banking-system/
├── README.md                                        # Complete setup, diagrams, design note & run guide
├── Banking_Transaction_System_Presentation.pptx     # 14-slide visual viva deck (diagrams, UI screenshots & speaker notes)
├── TEST_GUIDE.md                                    # Which test is in which file + terminal commands
├── sql/                                             # Normalized DDL, seed data, 5 reports, transactional SQL, EXPLAIN
├── evidence/                                        # Auto-generated test & 50k benchmark evidence + ER/Arch diagrams
├── logs/banking-system.log                          # Rolling JSON structured application logs
├── frontend/                                        # React 19 + Vite source (bundled into src/main/resources/static/)
└── src/
    ├── main/java/com/banking/banking_system/        # Controllers, Services, Repositories, Entities, Security, Logging
    └── test/java/com/banking/banking_system/        # Unit (Mockito), Concurrency, Audit, Logging, Web & 50k Benchmark
```
