package com.dexentric.expense.common.exception;

/** Thrown when a row does not exist, or the caller is not allowed to know it exists. Maps to HTTP 404. */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
