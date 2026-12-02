package com.dexentric.expense.common.exception;

/** Thrown when the caller is known but not allowed to do this action. Maps to HTTP 403. */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
