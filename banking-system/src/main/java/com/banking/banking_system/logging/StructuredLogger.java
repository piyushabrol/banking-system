package com.banking.banking_system.logging;

import org.slf4j.Logger;
import org.slf4j.MDC;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class StructuredLogger {

    public static final String MDC_TRANSACTION_ID = "transactionId";
    public static final String MDC_ACCOUNT = "account";
    public static final String MDC_SOURCE_ACCOUNT = "sourceAccount";
    public static final String MDC_DESTINATION_ACCOUNT = "destinationAccount";
    public static final String MDC_OPERATION = "operation";
    public static final String MDC_RESULT = "result";
    public static final String MDC_DURATION_MS = "durationMs";
    public static final String MDC_ERROR_CATEGORY = "errorCategory";
    public static final String MDC_EXCEPTION_TYPE = "exceptionType";

    private static final String[] MANAGED_KEYS = {
            MDC_TRANSACTION_ID,
            MDC_ACCOUNT,
            MDC_SOURCE_ACCOUNT,
            MDC_DESTINATION_ACCOUNT,
            MDC_OPERATION,
            MDC_RESULT,
            MDC_DURATION_MS,
            MDC_ERROR_CATEGORY,
            MDC_EXCEPTION_TYPE
    };

    private StructuredLogger() {
    }

    public static long elapsedMillis(long startTimeNanos) {
        return Math.max(0L, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startTimeNanos));
    }

    public static EventBuilder event(Logger logger) {
        return new EventBuilder(logger);
    }

    public static final class EventBuilder {

        private final Logger logger;
        private final Map<String, String> fields = new HashMap<>();

        private EventBuilder(Logger logger) {
            this.logger = logger;
        }

        public EventBuilder transactionId(String transactionId) {
            return putIfPresent(MDC_TRANSACTION_ID, transactionId);
        }

        public EventBuilder account(String account) {
            return putIfPresent(MDC_ACCOUNT, account);
        }

        public EventBuilder sourceAccount(String sourceAccount) {
            return putIfPresent(MDC_SOURCE_ACCOUNT, sourceAccount);
        }

        public EventBuilder destinationAccount(String destinationAccount) {
            return putIfPresent(MDC_DESTINATION_ACCOUNT, destinationAccount);
        }

        public EventBuilder operation(String operation) {
            return putIfPresent(MDC_OPERATION, operation);
        }

        public EventBuilder result(String result) {
            return putIfPresent(MDC_RESULT, result);
        }

        public EventBuilder durationMs(long durationMs) {
            fields.put(MDC_DURATION_MS, Long.toString(durationMs));
            return this;
        }

        public EventBuilder errorCategory(String errorCategory) {
            return putIfPresent(MDC_ERROR_CATEGORY, errorCategory);
        }

        public EventBuilder exceptionType(String exceptionType) {
            return putIfPresent(MDC_EXCEPTION_TYPE, exceptionType);
        }

        public EventBuilder exception(Throwable throwable) {
            if (throwable != null) {
                fields.put(MDC_EXCEPTION_TYPE, throwable.getClass().getSimpleName());
            }
            return this;
        }

        public void debug(String message) {
            logWithMdc(() -> logger.debug(message));
        }

        public void info(String message) {
            logWithMdc(() -> logger.info(message));
        }

        public void warn(String message) {
            logWithMdc(() -> logger.warn(message));
        }

        public void error(String message, Throwable throwable) {
            logWithMdc(() -> {
                if (throwable != null) {
                    logger.error(message, throwable);
                } else {
                    logger.error(message);
                }
            });
        }

        private EventBuilder putIfPresent(String key, String value) {
            if (value != null && !value.isBlank()) {
                fields.put(key, value);
            }
            return this;
        }

        private void logWithMdc(Runnable logAction) {
            Map<String, String> previous = new HashMap<>();
            for (String key : MANAGED_KEYS) {
                String existing = MDC.get(key);
                if (existing != null) {
                    previous.put(key, existing);
                }
                String next = fields.get(key);
                if (next != null) {
                    MDC.put(key, next);
                } else {
                    MDC.remove(key);
                }
            }
            try {
                logAction.run();
            } finally {
                for (String key : MANAGED_KEYS) {
                    String prior = previous.get(key);
                    if (prior != null) {
                        MDC.put(key, prior);
                    } else {
                        MDC.remove(key);
                    }
                }
            }
        }
    }
}
