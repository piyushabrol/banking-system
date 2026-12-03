# TEST GUIDE — Which test is in which file and how to run it

**Student:** Piyush Abrol  |  **UID:** 2311981377

Run every command from the project root folder (`banking-system`) in a PowerShell terminal.

## One-time setup
1. Make sure MySQL is running on `localhost:3306` and the test database exists:
   ```sql
   CREATE DATABASE IF NOT EXISTS banking_test_db;
   ```
2. If Maven says "JAVA_HOME not defined", set it in the terminal:
   ```powershell
   $env:JAVA_HOME = 'C:\Users\abrol\Downloads\jdk-17.0.15_windows-x64_bin\jdk-17.0.15'
   ```

---

## 1) Run all tests at once (28 tests)
```powershell
.\mvnw.cmd test
```
Expected: `Tests run: 28, Failures: 0, Errors: 0` and `BUILD SUCCESS`.
(The 50,000-transaction benchmark is **not** part of this run. It is run separately, see the table below.)

---

## 2) Test table — what each test checks, where it lives, how to run it

| # | What the test checks | File (under `src/test/java/com/banking/banking_system/`) | Command | Evidence file (auto-generated) |
| :-: | :--- | :--- | :--- | :--- |
| 1 | **Mandatory concurrency test:** balance ₹10,000, withdrawals of ₹7,000 and ₹5,000 at the same time. Only one succeeds and the balance never goes negative. | `concurrency/TransactionConcurrencyTest.java` → `testConcurrentWithdrawals` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentWithdrawals" test` | `evidence/01_concurrent_withdrawal_evidence.md` |
| 2 | **Deadlock test:** A→B and B→A at the same time, plus a 20-thread burst. Zero deadlocks. | `concurrency/TransactionConcurrencyTest.java` → `testOppositeDirectionTransfers` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testOppositeDirectionTransfers" test` | `evidence/02_deadlock_prevention_evidence.md` |
| 3 | **Idempotency (2 mandatory tests):** the same transaction ID sent 3 times in a row, and sent by 10 threads at once. Money is debited only once. | `concurrency/TransactionConcurrencyTest.java` → `testConcurrentTransfers` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentTransfers" test` | `evidence/03_idempotency_2_mandatory_tests_evidence.md` |
| 4 | **Rollback and custom exceptions:** insufficient balance, inactive account and missing account leave balances unchanged, and the failure audit is still saved. | `concurrency/TransactionConcurrencyTest.java` → `testAtomicRollbackAndFailureAuditEvidence` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testAtomicRollbackAndFailureAuditEvidence" test` | `evidence/04_rollback_and_exception_audit_evidence.md` |
| 5 | **Unit tests (Mockito):** validations, sorted lock order, duplicate ID short-circuit, custom exceptions (6 tests). | `unit/BankingServiceUnitTest.java` | `.\mvnw.cmd -Dtest=BankingServiceUnitTest test` | `evidence/06_junit_unit_tests_evidence.md` |
| 6 | **Audit tests:** success and failed audit rows, failure audit survives rollback, no duplicate audit rows for duplicate IDs (7 tests). | `audit/TransactionAuditTest.java` | `.\mvnw.cmd -Dtest=TransactionAuditTest test` | — (verified in the database) |
| 7 | **Audit failure safety:** if saving the audit fails, the operation must not return success (2 tests). | `audit/TransactionAuditPersistenceFailureTest.java` | `.\mvnw.cmd -Dtest=TransactionAuditPersistenceFailureTest test` | — |
| 8 | **Structured logging:** JSON log contains transactionId, account, thread, operation, result, duration, errorCategory (3 tests). | `logging/StructuredLoggingTest.java` | `.\mvnw.cmd -Dtest=StructuredLoggingTest test` | `evidence/07_structured_logging_evidence.md` |
| 9 | **Web API, JWT login and the 5 SQL report endpoints** (5 tests). | `web/WebApiAndFrontendTest.java` | `.\mvnw.cmd -Dtest=WebApiAndFrontendTest test` | — |
| 10 | **Application starts correctly** (context load). | `BankingSystemApplicationTests.java` | `.\mvnw.cmd -Dtest=BankingSystemApplicationTests test` | — |
| 11 | **50,000 transactions × 1, 5, 10 and 20 workers** (long test, about 7 minutes). | `performance/TransactionPerformanceBenchmark.java` | `.\mvnw.cmd -Dtest=TransactionPerformanceBenchmark test` | `evidence/05_performance_50000_transactions_evidence.md` |

> Tests #1–#4 are in the same file. To run all four together:
> `.\mvnw.cmd -Dtest=TransactionConcurrencyTest test`

---

## 3) SQL scripts (run in MySQL, not from Java)

| Purpose | File | Command |
| :--- | :--- | :--- |
| Create tables (DDL) | `sql/01_schema.sql` | `mysql -u root -p < sql/01_schema.sql` |
| Load demo data (**warning: truncates existing data**) | `sql/02_seed_data.sql` | `mysql -u root -p banking_db < sql/02_seed_data.sql` |
| 5 required reports | `sql/03_reports.sql` | `mysql -u root -p banking_db < sql/03_reports.sql` |
| Transaction + `FOR UPDATE` + stored procedure | `sql/04_transactional_sql.sql` | `mysql -u root -p banking_db < sql/04_transactional_sql.sql` |
| `EXPLAIN` / `EXPLAIN ANALYZE` | `sql/05_explain_analysis.sql` | `mysql -u root -p banking_db < sql/05_explain_analysis.sql` |

If the `mysql` command is not found, use the full path:
`& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root -p`

---

## 4) Run the application (to see the UI)
```powershell
.\mvnw.cmd spring-boot:run
```
Open `http://localhost:8080`
- Admin: `admin@corebank.com` / `Admin@123`
- Demo customer (if the seed script was loaded): `aarav.sharma@bankdemo.com` / `Pass@123`

---

## 5) The 3 most useful commands for a live demo
```powershell
# 1. Mandatory concurrency test (₹10,000 → ₹7,000 vs ₹5,000)
.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentWithdrawals" test

# 2. Duplicate transaction test
.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentTransfers" test

# 3. Run everything
.\mvnw.cmd test
```
After each run, open the matching file in the `evidence/` folder to show the fresh timestamp, timings and balances.
