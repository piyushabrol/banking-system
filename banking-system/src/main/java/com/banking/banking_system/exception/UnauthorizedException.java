package com.banking.banking_system.exception;

/** Missing, invalid, or expired credentials / JWT (HTTP 401). */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
