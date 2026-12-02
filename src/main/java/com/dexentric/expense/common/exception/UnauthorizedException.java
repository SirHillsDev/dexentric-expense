package com.dexentric.expense.common.exception;

/** Thrown when login fails or the caller is not authenticated. Maps to HTTP 401. */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
