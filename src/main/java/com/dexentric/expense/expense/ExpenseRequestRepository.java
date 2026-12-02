package com.dexentric.expense.expense;

import com.dexentric.expense.user.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Database access for expense requests. Business rules belong in the service layer, not here. */
public interface ExpenseRequestRepository extends JpaRepository<ExpenseRequest, UUID> {

    // Select ... where employee_id = ? order by created_at desc
    List<ExpenseRequest> findByEmployeeIdOrderByCreatedAtDesc(UUID employeeId);

    // Select ... where status = ? and required_approver_role = ?  (used for approver queues)
    List<ExpenseRequest> findByStatusAndRequiredApproverRole(ExpenseStatus status, Role requiredApproverRole);

    // Select ... where decided_by = ?  (requests this approver already decided)
    List<ExpenseRequest> findByDecidedById(UUID decidedById);

    // Select ... where employee_id = ? and idempotency_key = ?  (the retry lookup)
    Optional<ExpenseRequest> findByEmployeeIdAndIdempotencyKey(UUID employeeId, String idempotencyKey);
}
