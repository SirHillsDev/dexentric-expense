package com.dexentric.expense.expense;

import com.dexentric.expense.config.ExpenseProperties;
import com.dexentric.expense.user.Role;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ApprovalRoutingServiceImplTest {

    private final ApprovalRoutingServiceImpl routing =
            new ApprovalRoutingServiceImpl(new ExpenseProperties(new BigDecimal("500")));

    @Test
    void amountBelowThresholdGoesToTeamApprover() {
        assertThat(routing.requiredApproverRole(new BigDecimal("1"))).isEqualTo(Role.TEAM_APPROVER);
    }

    @Test
    void amountEqualToThresholdGoesToTeamApprover() {
        assertThat(routing.requiredApproverRole(new BigDecimal("500"))).isEqualTo(Role.TEAM_APPROVER);
        assertThat(routing.requiredApproverRole(new BigDecimal("500.00"))).isEqualTo(Role.TEAM_APPROVER);
    }

    @Test
    void amountAboveThresholdGoesToSeniorApprover() {
        assertThat(routing.requiredApproverRole(new BigDecimal("500.01"))).isEqualTo(Role.SENIOR_APPROVER);
    }

    @Test
    void thresholdIsConfigurable() {
        // Same amount, different configured threshold: the routing follows the configuration.
        ApprovalRoutingServiceImpl strict =
                new ApprovalRoutingServiceImpl(new ExpenseProperties(new BigDecimal("100")));
        ApprovalRoutingServiceImpl lenient =
                new ApprovalRoutingServiceImpl(new ExpenseProperties(new BigDecimal("1000")));

        assertThat(strict.requiredApproverRole(new BigDecimal("600"))).isEqualTo(Role.SENIOR_APPROVER);
        assertThat(lenient.requiredApproverRole(new BigDecimal("600"))).isEqualTo(Role.TEAM_APPROVER);
    }

    @Test
    void seniorApproverCanDecideTeamAndSeniorRequests() {
        assertThat(routing.canDecide(Role.SENIOR_APPROVER, Role.TEAM_APPROVER)).isTrue();
        assertThat(routing.canDecide(Role.SENIOR_APPROVER, Role.SENIOR_APPROVER)).isTrue();
    }

    @Test
    void teamApproverCannotDecideSeniorRequests() {
        assertThat(routing.canDecide(Role.TEAM_APPROVER, Role.SENIOR_APPROVER)).isFalse();
        assertThat(routing.canDecide(Role.TEAM_APPROVER, Role.TEAM_APPROVER)).isTrue();
    }

    @Test
    void employeeCanNeverDecide() {
        assertThat(routing.canDecide(Role.EMPLOYEE, Role.TEAM_APPROVER)).isFalse();
        assertThat(routing.canDecide(Role.EMPLOYEE, Role.SENIOR_APPROVER)).isFalse();
    }
}
