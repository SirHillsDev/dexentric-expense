package com.dexentric.expense.audit;

import com.dexentric.expense.expense.ExpenseStatus;

import java.time.LocalDateTime;
import java.util.UUID;

/** One audit row as returned by the API. Null actorId means the action was done by the system or an agent. */
public record AuditResponse(
        UUID id,
        AuditAction action,
        ActorType actorType,
        UUID actorId,
        ExpenseStatus fromStatus,
        ExpenseStatus toStatus,
        String comment,
        LocalDateTime createdAt) {

    /** Copies the fields out of the entity. Must run inside a transaction so the lazy actor resolves. */
    public static AuditResponse from(AuditLog log) {
        return new AuditResponse(
                log.getId(),
                log.getAction(),
                log.getActorType(),
                log.getActor() == null ? null : log.getActor().getId(),
                log.getFromStatus(),
                log.getToStatus(),
                log.getComment(),
                log.getCreatedAt());
    }
}
