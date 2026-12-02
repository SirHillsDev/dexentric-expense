package com.dexentric.expense.expense;

/** Lifecycle of an expense request. Stored as its name in the "status" column. */
public enum ExpenseStatus {
    PENDING_REVIEW,
    APPROVED,
    REJECTED
}
