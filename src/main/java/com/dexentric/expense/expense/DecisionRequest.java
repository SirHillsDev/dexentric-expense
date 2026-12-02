package com.dexentric.expense.expense;

/**
 * Body of approve and reject. The comment is optional for approve.
 * For reject, the service requires it to be non-blank.
 */
public record DecisionRequest(String comment) {
}
