package com.banking.banking_system.controller;

import com.banking.banking_system.service.PerformanceBenchmarkService;
import com.banking.banking_system.service.PerformanceBenchmarkService.BenchmarkSnapshot;
import com.banking.banking_system.service.PerformanceBenchmarkService.CleanupStats;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin-only endpoints (enforced by JwtAuthInterceptor under /api/reports/**)
 * to launch, monitor, clean up, and inspect multi-worker performance benchmarks from the UI.
 */
@RestController
@RequestMapping("/api/reports/benchmark")
public class BenchmarkController {

    public record StartBenchmarkRequest(Integer transactionsPerWorker, List<Integer> workers, Boolean autoCleanup) {
    }

    private final PerformanceBenchmarkService benchmarkService;

    public BenchmarkController(PerformanceBenchmarkService benchmarkService) {
        this.benchmarkService = benchmarkService;
    }

    @GetMapping("/status")
    public BenchmarkSnapshot getStatus() {
        return benchmarkService.getSnapshot();
    }

    @PostMapping("/start")
    public BenchmarkSnapshot start(@RequestBody(required = false) StartBenchmarkRequest request) {
        int txCount = (request != null && request.transactionsPerWorker() != null)
                ? request.transactionsPerWorker()
                : 50_000;
        List<Integer> workers = (request != null && request.workers() != null && !request.workers().isEmpty())
                ? request.workers()
                : List.of(1, 5, 10, 20);
        boolean autoCleanup = (request == null || request.autoCleanup() == null) || request.autoCleanup();
        return benchmarkService.startBenchmark(txCount, workers, autoCleanup);
    }

    @PostMapping("/stop")
    public BenchmarkSnapshot stop() {
        return benchmarkService.requestStop();
    }

    @DeleteMapping("/cleanup")
    public CleanupStats cleanup(@RequestParam(defaultValue = "false") boolean clearGraphs) {
        return benchmarkService.cleanupBenchmarkData(clearGraphs);
    }
}
