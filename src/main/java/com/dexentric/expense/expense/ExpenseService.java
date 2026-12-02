package com.dexentric.expense.expense;

import com.dexentric.expense.audit.AuditResponse;
import com.dexentric.expense.security.AuthenticatedUser;

import java.util.List;
import java.util.UUID;

/**
 * Use cases for expenses. Called by the REST controller and by agent tools.
 * Every method takes the actor, so the rules apply the same way for both callers.
 */
public interface ExpenseService {

    /** idempotencyKey may be null. With a key, a retry returns the original request (see ExpenseServiceImpl.create). */
    CreateOutcome create(AuthenticatedUser actor, CreateExpenseRequest request, String idempotencyKey);

    /** Requests this actor may see, optionally filtered by status (null means all statuses). */
    List<ExpenseResponse> listVisible(AuthenticatedUser actor, ExpenseStatus status);

    /** One request, or NotFoundException if the actor may not see it. */
    ExpenseResponse getVisible(AuthenticatedUser actor, UUID id);

    ExpenseResponse approve(UUID id, AuthenticatedUser actor, String comment);

    ExpenseResponse reject(UUID id, AuthenticatedUser actor, String comment);

    /** Sends a mock notification to the approver level of a pending request the caller can see. */
    ExpenseResponse notifyApprover(AuthenticatedUser actor, UUID id);

    /** Audit trail of one request, oldest first. Same visibility as getVisible. */
    List<AuditResponse> getAudit(AuthenticatedUser actor, UUID id);
}
