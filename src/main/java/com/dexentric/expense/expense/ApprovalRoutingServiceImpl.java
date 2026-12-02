package com.dexentric.expense.expense;

import com.dexentric.expense.config.ExpenseProperties;
import com.dexentric.expense.user.Role;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Pure approval rules. No database or clock, so it is easy to unit test.
 *
 * <p><b>Routing rule.</b> Compare the expense amount with the threshold
 * (config: EXPENSE_APPROVAL_THRESHOLD, default 500):
 * <ul>
 *   <li>amount &lt;= threshold: route to {@link Role#TEAM_APPROVER}</li>
 *   <li>amount &gt;  threshold: route to {@link Role#SENIOR_APPROVER}</li>
 * </ul>
 * <b>Limitation:</b> the comparison uses the amount exactly as submitted, in whatever
 * currency the expense uses. The threshold is not converted to other currencies, so
 * 500 USD and 500 NGN are treated the same. Currency conversion is out of scope for this prototype.
 *
 * <p><b>Decision rule.</b> Approver levels are ordered EMPLOYEE &lt; TEAM_APPROVER &lt; SENIOR_APPROVER.
 * An approver may decide a request if their level is at or above the level the request needs.
 * So a senior approver may decide team requests, but a team approver may not decide senior requests.
 * An employee may never decide anything.
 */
@Service
public class ApprovalRoutingServiceImpl implements ApprovalRoutingService {

    private final BigDecimal threshold;

    public ApprovalRoutingServiceImpl(ExpenseProperties properties) {
        this.threshold = properties.approvalThreshold();
    }

    @Override
    public Role requiredApproverRole(BigDecimal amount) {
        return amount.compareTo(threshold) <= 0 ? Role.TEAM_APPROVER : Role.SENIOR_APPROVER;
    }

    @Override
    public boolean canDecide(Role actorRole, Role requiredRole) {
        if (actorRole == Role.EMPLOYEE || requiredRole == Role.EMPLOYEE) {
            return false;
        }
        // Enum order is the approval level, so compare positions.
        return actorRole.ordinal() >= requiredRole.ordinal();
    }
}
