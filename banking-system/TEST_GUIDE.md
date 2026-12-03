# TEST GUIDE — Kaun sa test kahan hai aur kaise chalana hai

Sab commands project ke root folder (`banking-system`) me, PowerShell terminal par chalani hain.

## Pehle ek baar (Setup)
1. MySQL chalu ho (`localhost:3306`) aur `banking_test_db` bana ho:
   ```sql
   CREATE DATABASE IF NOT EXISTS banking_test_db;
   ```
2. Terminal me JAVA_HOME set karo (agar error aaye "JAVA_HOME not defined"):
   ```powershell
   $env:JAVA_HOME = 'C:\Users\abrol\Downloads\jdk-17.0.15_windows-x64_bin\jdk-17.0.15'
   ```

---

## 1) Saare tests ek saath (28 tests)
```powershell
.\mvnw.cmd test
```
Result: `Tests run: 28, Failures: 0, Errors: 0` → `BUILD SUCCESS`
(50,000 wala benchmark isme **nahi** chalta, wo alag chalana padta hai — neeche dekho.)

---

## 2) Test table — kaun sa test, kis file me, kya check karta hai

| # | Test kya check karta hai | File (path `src/test/java/com/banking/banking_system/...`) | Chalane ki command | Evidence file (auto banti hai) |
| :-: | :--- | :--- | :--- | :--- |
| 1 | **₹10,000 balance, ₹7,000 aur ₹5,000 ek saath withdraw** → sirf 1 successful, balance kabhi negative nahi | `concurrency/TransactionConcurrencyTest.java` → `testConcurrentWithdrawals` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentWithdrawals" test` | `evidence/01_concurrent_withdrawal_evidence.md` |
| 2 | **Deadlock test** — A→B aur B→A ek saath (+ 20 threads burst), 0 deadlock | `concurrency/TransactionConcurrencyTest.java` → `testOppositeDirectionTransfers` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testOppositeDirectionTransfers" test` | `evidence/02_deadlock_prevention_evidence.md` |
| 3 | **Idempotency (2 mandatory tests)** — same transaction ID 3 baar bhejo + 10 threads se ek saath bhejo → paisa sirf 1 baar kate | `concurrency/TransactionConcurrencyTest.java` → `testConcurrentTransfers` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentTransfers" test` | `evidence/03_idempotency_2_mandatory_tests_evidence.md` |
| 4 | **Rollback + custom exceptions** — insufficient balance / inactive / account not found par balance same rehta hai, failure audit save hota hai | `concurrency/TransactionConcurrencyTest.java` → `testAtomicRollbackAndFailureAuditEvidence` | `.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testAtomicRollbackAndFailureAuditEvidence" test` | `evidence/04_rollback_and_exception_audit_evidence.md` |
| 5 | **Unit tests (Mockito)** — validations, sorted lock order, duplicate id, custom exceptions (6 tests) | `unit/BankingServiceUnitTest.java` | `.\mvnw.cmd -Dtest=BankingServiceUnitTest test` | `evidence/06_junit_unit_tests_evidence.md` |
| 6 | **Audit tests** — success/failed audit rows, rollback ke baad bhi failure audit bachta hai, duplicate par duplicate audit nahi (7 tests) | `audit/TransactionAuditTest.java` | `.\mvnw.cmd -Dtest=TransactionAuditTest test` | — (DB me verify hota hai) |
| 7 | **Audit fail ho jaye to success return nahi hona chahiye** (2 tests) | `audit/TransactionAuditPersistenceFailureTest.java` | `.\mvnw.cmd -Dtest=TransactionAuditPersistenceFailureTest test` | — |
| 8 | **Structured logging** — JSON log me transactionId, account, thread, operation, result, duration, errorCategory (3 tests) | `logging/StructuredLoggingTest.java` | `.\mvnw.cmd -Dtest=StructuredLoggingTest test` | `evidence/07_structured_logging_evidence.md` |
| 9 | **Web API + JWT login + 5 SQL reports API** (5 tests) | `web/WebApiAndFrontendTest.java` | `.\mvnw.cmd -Dtest=WebApiAndFrontendTest test` | — |
| 10 | **App start hota hai ya nahi** (context load) | `BankingSystemApplicationTests.java` | `.\mvnw.cmd -Dtest=BankingSystemApplicationTests test` | — |
| 11 | **50,000 transactions × 1, 5, 10, 20 workers** (lamba test, ~7 minute) | `performance/TransactionPerformanceBenchmark.java` | `.\mvnw.cmd -Dtest=TransactionPerformanceBenchmark test` | `evidence/05_performance_50000_transactions_evidence.md` |

> Note: Test #1–#4 ek hi file me hain (`TransactionConcurrencyTest.java`), isliye poori file ek saath chalani ho to:
> `.\mvnw.cmd -Dtest=TransactionConcurrencyTest test`

---

## 3) SQL "tests" (MySQL me chalte hain, Java se nahi)

| Kya | File | Command |
| :--- | :--- | :--- |
| Tables banana (DDL) | `sql/01_schema.sql` | `mysql -u root -p < sql/01_schema.sql` |
| Demo data daalna (⚠ purana data TRUNCATE karta hai) | `sql/02_seed_data.sql` | `mysql -u root -p banking_db < sql/02_seed_data.sql` |
| 5 required reports | `sql/03_reports.sql` | `mysql -u root -p banking_db < sql/03_reports.sql` |
| Transaction + FOR UPDATE + stored procedure | `sql/04_transactional_sql.sql` | `mysql -u root -p banking_db < sql/04_transactional_sql.sql` |
| EXPLAIN / EXPLAIN ANALYZE | `sql/05_explain_analysis.sql` | `mysql -u root -p banking_db < sql/05_explain_analysis.sql` |

(Agar `mysql` command na mile to poora path use karo: `& "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe" -u root -p`)

---

## 4) Project chalana (UI dekhne ke liye)
```powershell
.\mvnw.cmd spring-boot:run
```
Browser: `http://localhost:8080`
- Admin: `admin@corebank.com` / `Admin@123`
- Demo customer (agar seed load kiya ho): `aarav.sharma@bankdemo.com` / `Pass@123`

---

## 5) Demo ke time sabse kaam ke 3 commands (viva me ye chalao)
```powershell
# 1. Mandatory concurrency test (₹10,000 → ₹7,000 vs ₹5,000)
.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentWithdrawals" test

# 2. Duplicate transaction test
.\mvnw.cmd "-Dtest=TransactionConcurrencyTest#testConcurrentTransfers" test

# 3. Saare tests ek saath
.\mvnw.cmd test
```
Har run ke baad `evidence/` folder ki file khol ke naye timestamp, time aur balances dikha sakte ho.
