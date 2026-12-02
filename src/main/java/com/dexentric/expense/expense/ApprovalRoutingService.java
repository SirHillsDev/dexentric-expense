package com.dexentric.expense.expense;

import com.dexentric.expense.user.Role;

import java.math.BigDecimal;

/** The approval rules: which approver level an expense needs, and who may decide. */
public interface ApprovalRoutingService {

    /** Returns the approver role an expense of this amount must be routed to. */
    Role requiredApproverRole(BigDecimal amount);

    /** Returns true if an actor with actorRole may approve or reject a request that needs requiredRole. */
    boolean canDecide(Role actorRole, Role requiredRole);
}
