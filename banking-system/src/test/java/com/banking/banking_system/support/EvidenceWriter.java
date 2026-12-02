package com.banking.banking_system.support;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Utility used by automated test & benchmark suites to persist live execution metrics,
 * timings, balances, and diagrams directly into the {@code evidence/} directory.
 */
public final class EvidenceWriter {

    private static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private EvidenceWriter() {
    }

    public static String nowTimestamp() {
        return LocalDateTime.now().format(TS_FMT);
    }

    public static Path write(String fileName, String markdownContent) {
        try {
            Path dir = Path.of("evidence");
            Files.createDirectories(dir);
            Path target = dir.resolve(fileName);
            Files.writeString(target, markdownContent, StandardCharsets.UTF_8);
            System.out.println("[EvidenceWriter] Saved execution evidence -> " + target.toAbsolutePath());
            return target;
        } catch (Exception ex) {
            throw new RuntimeException("Failed to write evidence file: " + fileName, ex);
        }
    }
}
