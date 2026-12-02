package com.dexentric.expense.expense;

/**
 * Result of creating an expense.
 * replayed = false: a new expense was created (HTTP 201).
 * replayed = true: a retry with the same Idempotency-Key returned the original (HTTP 200).
 */
public record CreateOutcome(ExpenseResponse expense, boolean replayed) {
}
