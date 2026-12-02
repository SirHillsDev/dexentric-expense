package com.dexentric.expense.audit;

/** What happened. RECOMMENDED and TOOL_INVOKED are only written for agent activity. */
public enum AuditAction {
    SUBMITTED,
    ROUTED,
    APPROVED,
    REJECTED,
    APPROVAL_DENIED,
    // An agent suggested a decision. The request stays PENDING_REVIEW.
    RECOMMENDED,
    // An agent tool was called (success or failure). Written even when no expense is involved.
    TOOL_INVOKED
}
