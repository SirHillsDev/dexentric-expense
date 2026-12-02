package com.dexentric.expense.expense;

import com.dexentric.expense.user.Role;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/** Body returned for an expense. A DTO, so the entity and its user links are never exposed. */
public record ExpenseResponse(
        UUID id,
        UUID employeeId,
        String description,
        BigDecimal amount,
        String currency,
        String category,
        ExpenseStatus status,
        Role requiredApproverRole,
        UUID decidedBy,
        String decisionComment,
        LocalDateTime decidedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {

    /** Copies the fields out of the entity. Must run inside a transaction so the lazy links resolve. */
    public static ExpenseResponse from(ExpenseRequest e) {
        return new ExpenseResponse(
                e.getId(),
                e.getEmployee().getId(),
                e.getDescription(),
                e.getAmount(),
                e.getCurrency(),
                e.getCategory(),
                e.getStatus(),
                e.getRequiredApproverRole(),
                e.getDecidedBy() == null ? null : e.getDecidedBy().getId(),
                e.getDecisionComment(),
                e.getDecidedAt(),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }
}
