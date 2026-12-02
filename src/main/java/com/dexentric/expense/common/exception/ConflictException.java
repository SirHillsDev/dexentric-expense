package com.dexentric.expense.common.exception;

/** Thrown when the request conflicts with the current state, e.g. deciding an already decided expense. Maps to HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
