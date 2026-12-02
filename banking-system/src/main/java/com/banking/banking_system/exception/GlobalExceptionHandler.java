package com.banking.banking_system.exception;

import com.banking.banking_system.logging.StructuredLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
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
                .operation("EXCEPTION_HANDLING")
                .result("FAILED")
                .errorCategory("INSUFFICIENT_BALANCE")
                .exception(exception)
                .warn("Handled business exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(AccountNotFoundException.class)
    public ResponseEntity<String> handleAccountNotFound(
            AccountNotFoundException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("FAILED")
                .errorCategory("ACCOUNT_NOT_FOUND")
                .exception(exception)
                .warn("Handled account not found exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.NOT_FOUND)
                .body(exception.getMessage());
    }

    @ExceptionHandler(DuplicateTransactionException.class)
    public ResponseEntity<String> handleDuplicateTransaction(
            DuplicateTransactionException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("REJECTED")
                .errorCategory("DUPLICATE_TRANSACTION")
                .exception(exception)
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
                .operation("EXCEPTION_HANDLING")
                .result("REJECTED")
                .errorCategory(errorCategory)
                .exception(exception)
                .warn("Handled invalid transaction exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> handleIllegalArgument(
            IllegalArgumentException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("REJECTED")
                .errorCategory("VALIDATION_ERROR")
                .exception(exception)
                .warn("Handled validation exception: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.BAD_REQUEST)
                .body(exception.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<String> handleDataIntegrityViolation(
            DataIntegrityViolationException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("FAILED")
                .errorCategory("DATA_INTEGRITY_VIOLATION")
                .exception(exception)
                .warn("Handled data integrity violation: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.CONFLICT)
                .body("Operation violates a database uniqueness or integrity constraint (duplicate email, account number, or transaction ID).");
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<String> handleUnauthorized(UnauthorizedException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("REJECTED")
                .errorCategory("UNAUTHORIZED")
                .exception(exception)
                .warn("Handled authentication failure: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.UNAUTHORIZED)
                .body(exception.getMessage());
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<String> handleForbidden(ForbiddenException exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("REJECTED")
                .errorCategory("ACCESS_DENIED")
                .exception(exception)
                .warn("Handled access denied: " + exception.getMessage());

        return ResponseEntity
                .status(HttpStatus.FORBIDDEN)
                .body(exception.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleGeneralException(Exception exception) {

        StructuredLogger.event(log)
                .operation("EXCEPTION_HANDLING")
                .result("FAILED")
                .errorCategory("UNEXPECTED_ERROR")
                .exception(exception)
                .error("Unhandled application exception: " + exception.getMessage(), exception);

        return ResponseEntity
                .status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(exception.getMessage() != null ? exception.getMessage() : "Internal server error");
    }
}