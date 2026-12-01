package com.banking.banking_system.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLogFormatter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public class BankingStructuredLogFormatter implements StructuredLogFormatter<ILoggingEvent> {

    private static final DateTimeFormatter TIMESTAMP_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final JsonWriter<ILoggingEvent> writer;

    public BankingStructuredLogFormatter() {
        this.writer = JsonWriter.<ILoggingEvent>of(members -> {
            members.add("timestamp", event -> formatTimestamp(event.getInstant()));
            members.add("level", event -> event.getLevel().toString());
            members.add("transactionId", event -> getMdc(event, StructuredLogger.MDC_TRANSACTION_ID)).whenNotNull();
            members.add("account", event -> getMdc(event, StructuredLogger.MDC_ACCOUNT)).whenNotNull();
            members.add("sourceAccount", event -> getMdc(event, StructuredLogger.MDC_SOURCE_ACCOUNT)).whenNotNull();
            members.add("destinationAccount", event -> getMdc(event, StructuredLogger.MDC_DESTINATION_ACCOUNT))
                    .whenNotNull();
            members.add("thread", ILoggingEvent::getThreadName);
            members.add("operation", event -> getMdc(event, StructuredLogger.MDC_OPERATION)).whenNotNull();
            members.add("result", event -> getMdc(event, StructuredLogger.MDC_RESULT)).whenNotNull();
            members.add("durationMs", event -> parseDuration(getMdc(event, StructuredLogger.MDC_DURATION_MS)))
                    .whenNotNull();
            members.add("errorCategory", event -> getMdc(event, StructuredLogger.MDC_ERROR_CATEGORY)).whenNotNull();
            members.add("exceptionType", this::resolveExceptionType).whenNotNull();
            members.add("logger", ILoggingEvent::getLoggerName);
            members.add("message", ILoggingEvent::getFormattedMessage);
            members.add("stackTrace", this::formatThrowable).whenNotNull();
        }).withNewLineAtEnd();
    }

    @Override
    public String format(ILoggingEvent event) {
        return writer.writeToString(event);
    }

    private String formatTimestamp(Instant instant) {
        return LocalDateTime.ofInstant(instant, ZoneId.systemDefault()).format(TIMESTAMP_FORMATTER);
    }

    private String getMdc(ILoggingEvent event, String key) {
        String value = event.getMDCPropertyMap().get(key);
        return (value == null || value.isBlank()) ? null : value;
    }

    private Long parseDuration(String durationValue) {
        if (durationValue == null || durationValue.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(durationValue);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private String resolveExceptionType(ILoggingEvent event) {
        String mdcType = getMdc(event, StructuredLogger.MDC_EXCEPTION_TYPE);
        if (mdcType != null) {
            return mdcType;
        }
        IThrowableProxy throwableProxy = event.getThrowableProxy();
        if (throwableProxy != null) {
            String className = throwableProxy.getClassName();
            int lastDot = className.lastIndexOf('.');
            return lastDot >= 0 ? className.substring(lastDot + 1) : className;
        }
        return null;
    }

    private String formatThrowable(ILoggingEvent event) {
        IThrowableProxy throwableProxy = event.getThrowableProxy();
        if (throwableProxy == null) {
            return null;
        }
        return ThrowableProxyUtil.asString(throwableProxy);
    }
}
