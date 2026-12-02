# Evidence 05 — 50,000+ Transactions Multi-Worker Performance Benchmark

- **Auto-Generated Timestamp:** `2026-12-02 19:46:05.052`
- **Benchmark Class:** `com.banking.banking_system.performance.TransactionPerformanceBenchmark`
- **Workload per Configuration:** `50,000` atomic `TRANSFER` transactions (`200,000` total transactions executed across the 4 runs)
- **Account Pool:** `100` active accounts (`Random(42)` deterministic workload for fair comparison)
- **Worker Thread Configurations:** `1`, `5`, `10`, and `20` threads (`Executors.newFixedThreadPool`)
- **Peak Throughput Achieved:** **`860.93 TPS`** at **`20` worker threads**

---

## Worker-Wise Measured Performance Comparison

| Workers | Total Txns | Successful | Failed | Total Processing Time | Throughput (TPS) | Avg Latency | Speedup vs 1W | Observed DB Behavior / Bottleneck |
| :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :--- |
| **1** | `50,000` | `50,000` | `0` | `208,727 ms` (`208.73 s`) | **`239.55 TPS`** | `4.161 ms` | `1.00x` | Sequential single-thread baseline (1 JDBC connection active, zero lock contention) |
| **5** | `50,000` | `50,000` | `0` | `74,036 ms` (`74.04 s`) | **`675.35 TPS`** | `7.392 ms` | `2.82x` | Strong parallel scaling across 5 active JDBC connections; low row-lock overlap |
| **10** | `50,000` | `50,000` | `0` | `59,053 ms` (`59.05 s`) | **`846.69 TPS`** | `11.801 ms` | `3.53x` | Matches HikariCP default pool size (10 connections); near peak DB throughput |
| **20** | `50,000` | `50,000` | `0` | `58,076 ms` (`58.08 s`) | **`860.93 TPS`** | `23.223 ms` | `3.59x` | Exceeds 10-connection HikariCP pool + increased FOR UPDATE wait & redo-log flush contention |

---

## Throughput Scaling Chart (TPS vs Worker Threads)
```mermaid
xychart-beta
    title "Throughput (Transactions Per Second) Across 1, 5, 10, 20 Workers"
    x-axis ["1 Worker", "5 Workers", "10 Workers", "20 Workers"]
    y-axis "Transactions / Sec (TPS)" 0 --> 1000
    bar [239.55, 675.35, 846.69, 860.93]
    line [239.55, 675.35, 846.69, 860.93]
```

## Total Processing Time Chart (Seconds for 50,000 Transactions)
```mermaid
xychart-beta
    title "Total Wall-Clock Execution Time (Seconds) for 50,000 Transactions"
    x-axis ["1 Worker", "5 Workers", "10 Workers", "20 Workers"]
    y-axis "Execution Time (Seconds)" 0 --> 220
    bar [208.73, 74.04, 59.05, 58.08]
```

---

## Why Increasing Thread Count Exhibits Diminishing Returns (Bottleneck Analysis)
1. **HikariCP JDBC Connection Pool Ceiling (`maximum-pool-size = 10`):**
   - Moving from `1 -> 5 -> 10` workers utilizes idle JDBC connections in parallel, sharply increasing TPS.
   - At `20` workers, only `10` threads can hold active MySQL connections simultaneously while the remaining `10` threads queue on `HikariPool.getConnection()`, increasing average per-task latency without proportional throughput gain.
2. **InnoDB Row-Level Lock Contention (`SELECT ... FOR UPDATE`):**
   - Every transfer locks **2 accounts** in ascending account-number order. Across `100` accounts with `20` concurrent threads, up to `20–40%` of accounts are locked at any instant, causing brief queueing on hot accounts (with **zero deadlocks** due to deterministic lock ordering).
3. **Transactional Disk I/O & Redo Log Flush (`COMMIT` Durability):**
   - Each `transferMoney()` executes `2` `SELECT ... FOR UPDATE` queries, `1` post-lock idempotency `SELECT`, `2` `UPDATE account` statements, `1` `INSERT INTO transactions`, `1` `INSERT INTO transaction_audit`, and an atomic InnoDB redo-log commit flush.
4. **CPU Context-Switching & Thread Coordination Overhead:**
   - Beyond physical CPU core count and DB connection capacity, extra worker threads add OS thread context-switching and lock-handoff latency.
