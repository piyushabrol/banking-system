package com.banking.banking_system.performance;

import com.banking.banking_system.dto.TransferRequest;
import com.banking.banking_system.entity.Account;
import com.banking.banking_system.entity.Customer;
import com.banking.banking_system.repository.AccountRepository;
import com.banking.banking_system.repository.CustomerRepository;
import com.banking.banking_system.service.TransactionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Tag("performance")
@TestPropertySource(properties = {
        "spring.jpa.show-sql=false",
        "spring.jpa.properties.hibernate.format_sql=false",
        "logging.level.org.hibernate.SQL=ERROR",
        "logging.level.org.hibernate=ERROR",
        "logging.level.com.banking.banking_system=ERROR"
})
public class TransactionPerformanceBenchmark {

    private static final int TRANSACTION_COUNT = 50_000;
    private static final int ACCOUNT_COUNT = 100;
    private static final BigDecimal INITIAL_BALANCE = new BigDecimal("10000000.00");
    private static final BigDecimal TRANSFER_AMOUNT = new BigDecimal("10.00");

    @Autowired
    private TransactionService transactionService;

    @Autowired
    private AccountRepository accountRepository;

    @Autowired
    private CustomerRepository customerRepository;

    public record BenchmarkResult(
            int workers,
            int totalSubmitted,
            int successful,
            int failed,
            long executionTimeMs,
            double tps,
            double avgLatencyMs,
            Map<String, Integer> failureCategories) {
    }

    private record TaskResult(boolean success, long latencyNanos, String failureCategory) {
    }

    @Test
    void runPerformanceBenchmarks() throws Exception {
        int[] workerConfigs = { 1, 5, 10, 20 };
        List<BenchmarkResult> results = new ArrayList<>();

        System.out.println("=========================================================================================");
        System.out.println("STARTING PERFORMANCE BENCHMARK SUITE");
        System.out.println("Workload per configuration: " + TRANSACTION_COUNT + " transactions across " + ACCOUNT_COUNT + " accounts");
        System.out.println("Worker configurations to test: " + Arrays.toString(workerConfigs));
        System.out.println("=========================================================================================");

        for (int workers : workerConfigs) {
            BenchmarkResult result = executeBenchmarkForWorkers(workers);
            results.add(result);
            Thread.sleep(1000);
        }

        printComparisonTable(results);

        // Assertions verifying completion
        for (BenchmarkResult res : results) {
            assertEquals(TRANSACTION_COUNT, res.totalSubmitted());
            assertEquals(TRANSACTION_COUNT, res.successful() + res.failed());
            assertTrue(res.successful() > 0, "At least some transactions should succeed");
            assertTrue(res.tps() > 0, "TPS should be positive");
        }
    }

    private BenchmarkResult executeBenchmarkForWorkers(int workers) throws Exception {
        System.out.println("\n-----------------------------------------------------------------------------------------");
        System.out.println("Executing Benchmark with " + workers + " worker thread(s)...");

        // 1. Create fresh test customer
        Customer customer = new Customer();
        customer.setName("Benchmark Customer W" + workers);
        customer.setEmail("bench_w" + workers + "_" + System.currentTimeMillis() + "@benchmark.com");
        customer = customerRepository.save(customer);

        // 2. Create fresh set of 100 test accounts with sufficient balance
        List<Account> accounts = new ArrayList<>(ACCOUNT_COUNT);
        for (int i = 0; i < ACCOUNT_COUNT; i++) {
            Account account = new Account();
            account.setAccountNumber(String.format("BW%d_ACC_%03d", workers, i));
            account.setBalance(INITIAL_BALANCE);
            account.setStatus("ACTIVE");
            account.setCustomer(customer);
            accounts.add(account);
        }
        accountRepository.saveAll(accounts);

        // 3. Pre-generate 50,000 unique transfer requests using fixed seed for exact reproducibility
        System.out.println("Generating " + TRANSACTION_COUNT + " unique transfer requests (seed=42)...");
        List<TransferRequest> requests = new ArrayList<>(TRANSACTION_COUNT);
        Random random = new Random(42);

        for (int i = 0; i < TRANSACTION_COUNT; i++) {
            int fromIdx = random.nextInt(ACCOUNT_COUNT);
            int toIdx;
            do {
                toIdx = random.nextInt(ACCOUNT_COUNT);
            } while (toIdx == fromIdx);

            TransferRequest req = new TransferRequest();
            req.setTransactionId(String.format("TXN_W%d_%06d", workers, i));
            req.setFromAccountNumber(accounts.get(fromIdx).getAccountNumber());
            req.setToAccountNumber(accounts.get(toIdx).getAccountNumber());
            req.setAmount(TRANSFER_AMOUNT);
            requests.add(req);
        }

        // 4. Setup ExecutorService and Start Barrier
        ExecutorService executor = Executors.newFixedThreadPool(workers);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger progressCounter = new AtomicInteger(0);

        List<Future<TaskResult>> futures = new ArrayList<>(TRANSACTION_COUNT);

        System.out.println("Submitting tasks to thread pool (size=" + workers + ")...");
        for (TransferRequest request : requests) {
            futures.add(executor.submit(() -> {
                startLatch.await();
                long taskStart = System.nanoTime();
                try {
                    transactionService.transferMoney(request);
                    long taskLatency = System.nanoTime() - taskStart;
                    int count = progressCounter.incrementAndGet();
                    if (count % 10_000 == 0) {
                        System.out.println("  [Workers: " + workers + "] Completed " + count + " / " + TRANSACTION_COUNT + " transactions...");
                    }
                    return new TaskResult(true, taskLatency, null);
                } catch (Exception ex) {
                    long taskLatency = System.nanoTime() - taskStart;
                    String category = ex.getClass().getSimpleName();
                    progressCounter.incrementAndGet();
                    return new TaskResult(false, taskLatency, category);
                }
            }));
        }

        // 5. Release start barrier and measure total execution time
        System.out.println("Starting workload processing now...");
        long benchmarkStart = System.nanoTime();
        startLatch.countDown();

        // 6. Collect all results
        int successful = 0;
        int failed = 0;
        long totalLatencyNanos = 0;
        Map<String, Integer> failureCategories = new ConcurrentHashMap<>();

        for (Future<TaskResult> future : futures) {
            TaskResult taskResult = future.get();
            totalLatencyNanos += taskResult.latencyNanos();
            if (taskResult.success()) {
                successful++;
            } else {
                failed++;
                failureCategories.merge(taskResult.failureCategory(), 1, Integer::sum);
            }
        }

        long benchmarkEnd = System.nanoTime();
        long totalTimeNanos = benchmarkEnd - benchmarkStart;
        long totalTimeMs = TimeUnit.NANOSECONDS.toMillis(totalTimeNanos);
        double totalTimeSeconds = totalTimeNanos / 1_000_000_000.0;
        double tps = (successful + failed) / totalTimeSeconds;
        double avgLatencyMs = ((double) totalLatencyNanos / (successful + failed)) / 1_000_000.0;

        executor.shutdown();
        if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }

        System.out.printf("Done with %d worker(s): %d success, %d failed, Time: %d ms, TPS: %.2f, Avg Latency: %.3f ms\n",
                workers, successful, failed, totalTimeMs, tps, avgLatencyMs);

        if (!failureCategories.isEmpty()) {
            System.out.println("Failures breakdown: " + failureCategories);
        }

        return new BenchmarkResult(
                workers,
                TRANSACTION_COUNT,
                successful,
                failed,
                totalTimeMs,
                tps,
                avgLatencyMs,
                failureCategories);
    }

    private void printComparisonTable(List<BenchmarkResult> results) {
        System.out.println("\n=========================================================================================");
        System.out.println("PERFORMANCE BENCHMARK RESULTS COMPARISON TABLE");
        System.out.println("=========================================================================================");
        System.out.printf("%-8s | %-8s | %-10s | %-8s | %-12s | %-10s | %-14s%n",
                "Workers", "Total", "Successful", "Failed", "Time (ms)", "TPS", "Avg Latency(ms)");
        System.out.println("-----------------------------------------------------------------------------------------");

        for (BenchmarkResult res : results) {
            System.out.printf("%-8d | %-8d | %-10d | %-8d | %-12d | %-10.2f | %-14.3f%n",
                    res.workers(),
                    res.totalSubmitted(),
                    res.successful(),
                    res.failed(),
                    res.executionTimeMs(),
                    res.tps(),
                    res.avgLatencyMs());
        }
        System.out.println("=========================================================================================\n");
    }
}
