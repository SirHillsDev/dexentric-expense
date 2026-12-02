package com.dexentric.expense.common.exception;

import java.time.Instant;
import java.util.List;

/**
 * The JSON body returned for every error. Same shape for all errors:
 * {timestamp, status, error, message, fieldErrors}.
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        List<FieldErrorDetail> fieldErrors) {

    /** One bean-validation problem: which field, and what is wrong with it. */
    public record FieldErrorDetail(String field, String message) {
    }
}
