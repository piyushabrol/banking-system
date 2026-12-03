package com.banking.banking_system.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs multi-threaded transfer benchmarks against the real {@link TransactionService#transferMoney}
 * pipeline asynchronously so the Admin UI can track live progress and compare 1, 5, 10, and 20 workers.
 */
@Service
public class PerformanceBenchmarkService {

    private static final int DEFAULT_ACCOUNT_COUNT = 100;
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("10000000.00");
    private static final BigDecimal TRANSFER_AMOUNT = new BigDecimal("10.00");

    public record WorkerRunResult(
            int workers,
            int totalSubmitted,
            int successful,
            int failed,
            long executionTimeMs,
            double tps,
            double avgLatencyMs,
            Map<String, Integer> failureCategories) {
    }

    public record BenchmarkSnapshot(
            String state,
            int transactionCountPerWorker,
            List<Integer> workerConfigs,
            int currentWorkers,
            int completedInCurrentRun,
            boolean autoCleanup,
            long benchmarkRecordsInDb,
            String startedAt,
            String finishedAt,
            String message,
            List<WorkerRunResult> results) {
    }

    public record CleanupStats(
            int deletedTransactions,
            int deletedAudits,
            int deletedFailed,
            int deletedAccounts,
            int deletedCustomers,
            BenchmarkSnapshot snapshot) {
    }

    private record TaskOutcome(boolean success, long latencyNanos, String failureCategory) {
    }

    private final TransactionService transactionService;
    private final AccountRepository accountRepository;
    private final CustomerRepository customerRepository;
    private final JdbcTemplate jdbcTemplate;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean stopRequested = new AtomicBoolean(false);
    private final List<WorkerRunResult> completedResults = new CopyOnWriteArrayList<>();

    private volatile String state = "IDLE";
    private volatile int transactionCountPerWorker = 50_000;
    private volatile List<Integer> activeWorkerConfigs = List.of(1, 5, 10, 20);
    private volatile int currentWorkers = 0;
    private volatile AtomicInteger currentProgress = new AtomicInteger(0);
    private volatile boolean autoCleanupEnabled = true;
    private volatile String startedAt = null;
    private volatile String finishedAt = null;
    private volatile String message = "Ready to run multi-worker benchmark.";

    public PerformanceBenchmarkService(
            TransactionService transactionService,
            AccountRepository accountRepository,
            CustomerRepository customerRepository,
            JdbcTemplate jdbcTemplate) {
        this.transactionService = transactionService;
        this.accountRepository = accountRepository;
        this.customerRepository = customerRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    public long countBenchmarkRecordsInDb() {
        try {
            Long txCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM transactions WHERE transaction_id LIKE 'BMTX\\_%'", Long.class);
            Long accCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM account a INNER JOIN customer c ON c.id = a.customer_id WHERE c.email LIKE 'bm\\_%@benchmark.local'",
                    Long.class);
            return (txCount != null ? txCount : 0L) + (accCount != null ? accCount : 0L);
        } catch (Exception ex) {
            return 0L;
        }
    }

    public BenchmarkSnapshot getSnapshot() {
        return new BenchmarkSnapshot(
                state,
                transactionCountPerWorker,
                activeWorkerConfigs,
                currentWorkers,
                currentProgress.get(),
                autoCleanupEnabled,
                running.get() ? 0L : countBenchmarkRecordsInDb(),
                startedAt,
                finishedAt,
                message,
                new ArrayList<>(completedResults));
    }

    public synchronized BenchmarkSnapshot startBenchmark(
            int transactionsPerWorker,
            List<Integer> workersList,
            boolean autoCleanup) {
        if (running.get()) {
            throw new IllegalArgumentException("A benchmark is already running. Wait for it to finish or stop it first.");
        }
        if (transactionsPerWorker < 10 || transactionsPerWorker > 100_000) {
            throw new IllegalArgumentException("Transactions per worker must be between 10 and 100,000.");
        }
        List<Integer> sanitizedWorkers = (workersList == null || workersList.isEmpty())
                ? List.of(1, 5, 10, 20)
                : workersList.stream().filter(w -> w != null && w >= 1 && w <= 64).distinct().toList();
        if (sanitizedWorkers.isEmpty()) {
            throw new IllegalArgumentException("At least one valid worker count (1..64) is required.");
        }

        running.set(true);
        stopRequested.set(false);
        completedResults.clear();
        transactionCountPerWorker = transactionsPerWorker;
        activeWorkerConfigs = sanitizedWorkers;
        currentWorkers = sanitizedWorkers.get(0);
        currentProgress = new AtomicInteger(0);
        autoCleanupEnabled = autoCleanup;
        startedAt = LocalDateTime.now().toString();
        finishedAt = null;
        state = "RUNNING";
        message = "Initializing benchmark accounts and workload...";

        Thread runner = new Thread(
                () -> executeSuite(transactionsPerWorker, sanitizedWorkers, autoCleanup),
                "ui-benchmark-coordinator");
        runner.setDaemon(true);
        runner.start();

        return getSnapshot();
    }

    public synchronized CleanupStats cleanupBenchmarkData(boolean clearGraphs) {
        if (running.get()) {
            throw new IllegalArgumentException("Cannot delete benchmark records while a benchmark is running. Stop it first.");
        }

        int delFailed = jdbcTemplate.update("DELETE FROM failed_transaction WHERE transaction_id LIKE 'BMTX\\_%'");
        int delAudits = jdbcTemplate.update("DELETE FROM transaction_audit WHERE transaction_id LIKE 'BMTX\\_%'");
        int delTxns = jdbcTemplate.update("DELETE FROM transactions WHERE transaction_id LIKE 'BMTX\\_%'");
        int delAccounts = jdbcTemplate.update(
                "DELETE a FROM account a INNER JOIN customer c ON c.id = a.customer_id WHERE c.email LIKE 'bm\\_%@benchmark.local'");
        int delCustomers = jdbcTemplate.update("DELETE FROM customer WHERE email LIKE 'bm\\_%@benchmark.local'");

        if (clearGraphs) {
            completedResults.clear();
            state = "IDLE";
            message = "Benchmark database bundle and graphs cleared.";
        } else {
            message = String.format(
                    "Cleaned benchmark DB bundle (%d txns, %d audits, %d accounts removed). Graphs preserved.",
                    delTxns, delAudits, delAccounts);
        }

        return new CleanupStats(delTxns, delAudits, delFailed, delAccounts, delCustomers, getSnapshot());
    }

    public BenchmarkSnapshot requestStop() {
        if (running.get()) {
            stopRequested.set(true);
            message = "Stop requested — finishing in-flight tasks...";
        }
        return getSnapshot();
    }

    private void executeSuite(int txCount, List<Integer> workerConfigs, boolean autoCleanup) {
        LoggerContext ctx = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger bankingLogger = ctx.getLogger("com.banking.banking_system");
        Level previousLevel = bankingLogger.getLevel();
        // Suppress per-transaction DEBUG/INFO log I/O overhead during high-volume benchmark
        bankingLogger.setLevel(Level.ERROR);

        String runTag = Long.toString(System.currentTimeMillis(), 36).toUpperCase();

        try {
            for (int workers : workerConfigs) {
                if (stopRequested.get()) {
                    break;
                }
                currentWorkers = workers;
                currentProgress = new AtomicInteger(0);
                message = "Seeding " + DEFAULT_ACCOUNT_COUNT + " accounts for " + workers + "-worker run...";

                WorkerRunResult result = executeSingleWorkerConfig(runTag, workers, txCount);
                completedResults.add(result);
            }

            if (autoCleanup) {
                message = "Cleaning up temporary benchmark database records...";
                jdbcTemplate.update("DELETE FROM failed_transaction WHERE transaction_id LIKE 'BMTX\\_%'");
                jdbcTemplate.update("DELETE FROM transaction_audit WHERE transaction_id LIKE 'BMTX\\_%'");
                jdbcTemplate.update("DELETE FROM transactions WHERE transaction_id LIKE 'BMTX\\_%'");
                jdbcTemplate.update(
                        "DELETE a FROM account a INNER JOIN customer c ON c.id = a.customer_id WHERE c.email LIKE 'bm\\_%@benchmark.local'");
                jdbcTemplate.update("DELETE FROM customer WHERE email LIKE 'bm\\_%@benchmark.local'");
            }

            finishedAt = LocalDateTime.now().toString();
            String cleanNote = autoCleanup ? " (Temporary DB bundle auto-cleaned; graphs preserved.)" : "";
            if (stopRequested.get()) {
                state = "STOPPED";
                message = "Benchmark stopped by admin after " + completedResults.size() + " configuration(s)." + cleanNote;
            } else {
                state = "COMPLETED";
                message = "Completed all " + completedResults.size() + " worker configurations (" + txCount + " txns each)." + cleanNote;
            }
        } catch (Exception ex) {
            finishedAt = LocalDateTime.now().toString();
            state = "ERROR";
            message = "Benchmark failed: " + ex.getMessage();
        } finally {
            bankingLogger.setLevel(previousLevel);
            currentWorkers = 0;
            running.set(false);
        }
    }

    private WorkerRunResult executeSingleWorkerConfig(String runTag, int workers, int txCount) throws Exception {
        int accountCount = Math.min(DEFAULT_ACCOUNT_COUNT, Math.max(10, txCount));

        Customer customer = new Customer();
        customer.setName("Benchmark W" + workers + " (" + runTag + ")");
        customer.setEmail("bm_" + runTag.toLowerCase() + "_w" + workers + "@benchmark.local");
        customer = customerRepository.save(customer);

        List<Account> accounts = new ArrayList<>(accountCount);
        for (int i = 0; i < accountCount; i++) {
            Account account = new Account();
            account.setAccountNumber(String.format("BM%sW%d_%03d", runTag.substring(Math.max(0, runTag.length() - 4)), workers, i));
            account.setBalance(INITIAL_BALANCE);
            account.setStatus("ACTIVE");
            account.setCustomer(customer);
            accounts.add(account);
        }
        accountRepository.saveAll(accounts);

        List<TransferRequest> requests = new ArrayList<>(txCount);
        Random random = new Random(42L);
        for (int i = 0; i < txCount; i++) {
            int fromIdx = random.nextInt(accountCount);
            int toIdx;
            do {
                toIdx = random.nextInt(accountCount);
            } while (toIdx == fromIdx);

            TransferRequest req = new TransferRequest();
            req.setTransactionId(String.format("BMTX_%s_W%d_%06d", runTag, workers, i));
            req.setFromAccountNumber(accounts.get(fromIdx).getAccountNumber());
            req.setToAccountNumber(accounts.get(toIdx).getAccountNumber());
            req.setAmount(TRANSFER_AMOUNT);
            requests.add(req);
        }

        message = "Running " + txCount + " transactions across " + workers + " worker thread(s)...";

        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<TaskOutcome>> futures = new ArrayList<>(txCount);

        for (TransferRequest request : requests) {
            futures.add(executor.submit(() -> {
                startLatch.await();
                if (stopRequested.get()) {
                    return new TaskOutcome(false, 0L, "STOPPED");
                }
                long t0 = System.nanoTime();
                try {
                    transactionService.transferMoney(request);
                    long elapsed = System.nanoTime() - t0;
                    currentProgress.incrementAndGet();
                    return new TaskOutcome(true, elapsed, null);
                } catch (Exception ex) {
                    long elapsed = System.nanoTime() - t0;
                    currentProgress.incrementAndGet();
                    return new TaskOutcome(false, elapsed, ex.getClass().getSimpleName());
                }
            }));
        }

        long benchStart = System.nanoTime();
        startLatch.countDown();

        int successful = 0;
        int failed = 0;
        long totalLatencyNanos = 0L;
        Map<String, Integer> failureCategories = new LinkedHashMap<>();

        for (Future<TaskOutcome> future : futures) {
            TaskOutcome out = future.get();
            if ("STOPPED".equals(out.failureCategory())) {
                continue;
            }
            totalLatencyNanos += out.latencyNanos();
            if (out.success()) {
                successful++;
            } else {
                failed++;
                failureCategories.merge(out.failureCategory(), 1, Integer::sum);
            }
        }

        long totalTimeNanos = Math.max(1L, System.nanoTime() - benchStart);
        long totalTimeMs = TimeUnit.NANOSECONDS.toMillis(totalTimeNanos);
        int executed = successful + failed;
        double seconds = totalTimeNanos / 1_000_000_000.0;
        double tps = executed > 0 ? Math.round((executed / seconds) * 100.0) / 100.0 : 0.0;
        double avgLatencyMs = executed > 0
                ? Math.round((((double) totalLatencyNanos / executed) / 1_000_000.0) * 1000.0) / 1000.0
                : 0.0;

        executor.shutdown();
        if (!executor.awaitTermination(20, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }

        return new WorkerRunResult(
                workers,
                executed,
                successful,
                failed,
                Math.max(1L, totalTimeMs),
                tps,
                avgLatencyMs,
                failureCategories);
    }
}
