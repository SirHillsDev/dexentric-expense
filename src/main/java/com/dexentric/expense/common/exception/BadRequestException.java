package com.dexentric.expense.common.exception;

/** Thrown when input is invalid in a way only the business rules can detect. Maps to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
