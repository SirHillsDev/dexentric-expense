package com.dexentric.expense.audit;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/** Database access for the audit trail. */
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    // Select ... where expense_id = ? order by created_at asc, so history reads oldest first
    List<AuditLog> findByExpenseIdOrderByCreatedAtAsc(UUID expenseId);
}
