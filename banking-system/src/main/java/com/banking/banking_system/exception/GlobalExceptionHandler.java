package com.banking.banking_system.exception;

import com.banking.banking_system.logging.StructuredLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InsufficientBalanceException.class)
    public ResponseEntity<String> handleInsufficientBalance(
            InsufficientBalanceException exception) {

        StructuredLogger.event(log)
                .result("FAILED")
                .errorCategory("INSUFFICIENT_BALANCE")
                .warn("Handled business exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<String> handleAccountNotFound(
            AccountNotFoundException exception) {

        StructuredLogger.event(log)
                .result("FAILED")
                .errorCategory("ACCOUNT_NOT_FOUND")
                .warn("Handled account not found exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(exception.getMessage());
    }

    @ExceptionHandler(DuplicateTransactionException.class)
    public ResponseEntity<String> handleDuplicateTransaction(
            DuplicateTransactionException exception) {

        StructuredLogger.event(log)
                .result("REJECTED")
                .errorCategory("DUPLICATE_TRANSACTION")
                .warn("Handled duplicate transaction exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body(exception.getMessage());
    }

    @ExceptionHandler(InvalidTransactionException.class)
    public ResponseEntity<String> handleInvalidTransaction(
            InvalidTransactionException exception) {

        String errorCategory = (exception.getMessage() != null
                && exception.getMessage().toLowerCase().contains("inactive"))
                        ? "ACCOUNT_INACTIVE"
                        : "VALIDATION_ERROR";

        StructuredLogger.event(log)
                .result("REJECTED")
                .errorCategory(errorCategory)
                .warn("Handled invalid transaction exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleIllegalArgument(
            IllegalArgumentException exception) {

        StructuredLogger.event(log)
                .result("REJECTED")
                .errorCategory("VALIDATION_ERROR")
                .warn("Handled validation exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleGeneralException(Exception exception) {

        StructuredLogger.event(log)
                .result("FAILED")
                .errorCategory("UNEXPECTED_ERROR")
                .error("Unhandled application exception: " + exception.getMessage(), exception);

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(exception.getMessage() != null ? exception.getMessage() : "Internal server error");
    }
}