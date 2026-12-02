package com.dexentric.expense.agent;

import com.dexentric.expense.audit.AuditAction;
import com.dexentric.expense.audit.AuditLog;
import com.dexentric.expense.audit.AuditLogRepository;
import com.dexentric.expense.expense.ExpenseRequestRepository;
import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Writes the TOOL_INVOKED audit row. It runs in its own transaction (REQUIRES_NEW), so the row is
 * kept even when the tool call failed and its own changes were rolled back.
 */
@Component
@RequiredArgsConstructor
public class ToolAuditRecorder {

    private final AuditLogRepository auditLogRepository;
    private final ExpenseRequestRepository expenseRepository;
    private final UserRepository userRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(UUID expenseId, AuthenticatedUser actor, String toolName, String outcome, String argumentsJson) {
        AuditLog log = new AuditLog();
        // Link to the expense only if it exists. A failed call may name an id that does not exist.
        if (expenseId != null && expenseRepository.existsById(expenseId)) {
            log.setExpense(expenseRepository.getReferenceById(expenseId));
        }
        log.setActor(userRepository.getReferenceById(actor.id()));
        log.setActorType(actor.type());
        log.setAction(AuditAction.TOOL_INVOKED);
        log.setComment("tool=" + toolName + " outcome=" + outcome + " arguments=" + argumentsJson);
        auditLogRepository.save(log);
    }
}
