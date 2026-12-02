package com.dexentric.expense.expense;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.audit.AuditAction;
import com.dexentric.expense.audit.AuditLog;
import com.dexentric.expense.audit.AuditLogRepository;
import com.dexentric.expense.common.exception.BadRequestException;
import com.dexentric.expense.common.exception.ConflictException;
import com.dexentric.expense.common.exception.ForbiddenException;
import com.dexentric.expense.common.exception.NotFoundException;
import com.dexentric.expense.common.notification.NotificationService;
import com.dexentric.expense.config.ExpenseProperties;
import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.user.Role;
import com.dexentric.expense.user.User;
import com.dexentric.expense.user.UserRepository;
import com.dexentric.expense.common.exception.ConflictException;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceImplTest {

    @Mock ExpenseRequestRepository expenseRepository;
    @Mock AuditLogRepository auditLogRepository;
    @Mock UserRepository userRepository;
    @Mock NotificationService notificationService;

    ExpenseServiceImpl service;

    private final UUID employeeId = UUID.randomUUID();
    private final UUID teamApproverId = UUID.randomUUID();
    private final UUID seniorApproverId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        // Real routing rules with threshold 500, so the rules themselves are under test.
        ApprovalRoutingService routing =
                new ApprovalRoutingServiceImpl(new ExpenseProperties(new BigDecimal("500")));
        // The mocked transaction manager makes the template run the callback directly, with no real database transaction.
        service = new ExpenseServiceImpl(expenseRepository, auditLogRepository, userRepository,
                routing, notificationService,
                new TransactionTemplate(mock(PlatformTransactionManager.class)));
    }

    private User user(UUID id, Role role) {
        User u = new User();
        u.setId(id);
        u.setRole(role);
        u.setEmail(role + "@example.com");
        u.setFullName(role.name());
        return u;
    }

    private AuthenticatedUser actor(UUID id, Role role) {
        return new AuthenticatedUser(id, role, ActorType.USER);
    }

    // A pending expense owned by the employee, routed to the given approver level.
    private ExpenseRequest pendingExpense(Role requiredRole) {
        ExpenseRequest e = new ExpenseRequest();
        e.setId(UUID.randomUUID());
        e.setEmployee(user(employeeId, Role.EMPLOYEE));
        e.setStatus(ExpenseStatus.PENDING_REVIEW);
        e.setRequiredApproverRole(requiredRole);
        e.setAmount(new BigDecimal("100"));
        e.setCurrency("USD");
        e.setCategory("TRAVEL");
        e.setDescription("Taxi");
        return e;
    }

    private CreateExpenseRequest submission(String amount) {
        return new CreateExpenseRequest("Client dinner", new BigDecimal(amount), "NGN", "MEALS");
    }

    @Test
    void createSavesPendingRequestRoutesAndWritesSubmittedAndRoutedAudit() {
        when(userRepository.findById(employeeId)).thenReturn(Optional.of(user(employeeId, Role.EMPLOYEE)));
        when(expenseRepository.saveAndFlush(any(ExpenseRequest.class))).thenAnswer(inv -> {
            ExpenseRequest e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });

        ExpenseResponse result = service.create(actor(employeeId, Role.EMPLOYEE), submission("600"), null).expense();

        assertThat(result.status()).isEqualTo(ExpenseStatus.PENDING_REVIEW);
        assertThat(result.requiredApproverRole()).isEqualTo(Role.SENIOR_APPROVER);
        ArgumentCaptor<AuditLog> audit = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository, org.mockito.Mockito.times(2)).save(audit.capture());
        assertThat(audit.getAllValues()).extracting(AuditLog::getAction)
                .containsExactly(AuditAction.SUBMITTED, AuditAction.ROUTED);
        verify(notificationService).notifyApprover(result.id(), Role.SENIOR_APPROVER);
    }

    @Test
    void approveOnAlreadyDecidedRequestIsConflict() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        e.setStatus(ExpenseStatus.APPROVED);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.approve(e.getId(), actor(teamApproverId, Role.TEAM_APPROVER), null))
                .isInstanceOf(ConflictException.class);
    }

    @Test
    void teamApproverCannotApproveSeniorRequestAndDenialIsAudited() {
        ExpenseRequest e = pendingExpense(Role.SENIOR_APPROVER);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));
        when(userRepository.getReferenceById(teamApproverId)).thenReturn(user(teamApproverId, Role.TEAM_APPROVER));

        AuthenticatedUser team = actor(teamApproverId, Role.TEAM_APPROVER);
        assertThatThrownBy(() -> service.approve(e.getId(), team, "ok"))
                .isInstanceOf(ForbiddenException.class);

        ArgumentCaptor<AuditLog> audit = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(audit.capture());
        assertThat(audit.getValue().getAction()).isEqualTo(AuditAction.APPROVAL_DENIED);
        assertThat(e.getStatus()).isEqualTo(ExpenseStatus.PENDING_REVIEW); // not changed
    }

    @Test
    void approverCannotDecideOwnRequest() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        e.setEmployee(user(teamApproverId, Role.TEAM_APPROVER)); // the approver is also the employee
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));
        when(userRepository.getReferenceById(teamApproverId)).thenReturn(user(teamApproverId, Role.TEAM_APPROVER));

        assertThatThrownBy(() -> service.approve(e.getId(), actor(teamApproverId, Role.TEAM_APPROVER), "ok"))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("own");
    }

    @Test
    void rejectWithBlankCommentIsBadRequest() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));

        assertThatThrownBy(() -> service.reject(e.getId(), actor(seniorApproverId, Role.SENIOR_APPROVER), "   "))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void seniorApproverCanApproveTeamRequest() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));
        when(userRepository.getReferenceById(seniorApproverId)).thenReturn(user(seniorApproverId, Role.SENIOR_APPROVER));

        ExpenseResponse result = service.approve(e.getId(), actor(seniorApproverId, Role.SENIOR_APPROVER), null);

        assertThat(result.status()).isEqualTo(ExpenseStatus.APPROVED);
        assertThat(result.decidedBy()).isEqualTo(seniorApproverId);
        ArgumentCaptor<AuditLog> audit = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(audit.capture());
        assertThat(audit.getValue().getAction()).isEqualTo(AuditAction.APPROVED);
    }

    // --- Idempotency ---

    private static final CreateExpenseRequest DINNER =
            new CreateExpenseRequest("Client dinner", new BigDecimal("600"), "NGN", "MEALS");

    // An existing request that was created with the given key and body.
    private ExpenseRequest savedWithKey(String key, CreateExpenseRequest body) {
        ExpenseRequest e = new ExpenseRequest();
        e.setId(UUID.randomUUID());
        e.setEmployee(user(employeeId, Role.EMPLOYEE));
        e.setDescription(body.description());
        e.setAmount(body.amount());
        e.setCurrency(body.currency());
        e.setCategory(body.category());
        e.setStatus(ExpenseStatus.PENDING_REVIEW);
        e.setRequiredApproverRole(Role.SENIOR_APPROVER);
        e.setIdempotencyKey(key);
        e.setRequestHash(ExpenseServiceImpl.requestHash(body));
        return e;
    }

    @Test
    void sameKeySameBodyReturnsOriginalWithoutNewAuditRowsOrNotification() {
        ExpenseRequest original = savedWithKey("key-1", DINNER);
        when(expenseRepository.findByEmployeeIdAndIdempotencyKey(employeeId, "key-1"))
                .thenReturn(Optional.of(original));

        CreateOutcome outcome = service.create(actor(employeeId, Role.EMPLOYEE), DINNER, "key-1");

        assertThat(outcome.replayed()).isTrue();
        assertThat(outcome.expense().id()).isEqualTo(original.getId());
        verify(expenseRepository, never()).saveAndFlush(any());
        verifyNoInteractions(auditLogRepository, notificationService);
    }

    @Test
    void sameKeyDifferentBodyIsConflict() {
        ExpenseRequest original = savedWithKey("key-1", DINNER);
        when(expenseRepository.findByEmployeeIdAndIdempotencyKey(employeeId, "key-1"))
                .thenReturn(Optional.of(original));
        CreateExpenseRequest different = new CreateExpenseRequest("Client dinner", new BigDecimal("700"), "NGN", "MEALS");

        assertThatThrownBy(() -> service.create(actor(employeeId, Role.EMPLOYEE), different, "key-1"))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Idempotency-Key was already used with a different request");
    }

    @Test
    void lostRaceRetriesAndReturnsTheWinnersRow() {
        ExpenseRequest winner = savedWithKey("key-2", DINNER);
        // First lookup finds nothing; the insert then loses the unique-index race; the retry finds the winner.
        when(expenseRepository.findByEmployeeIdAndIdempotencyKey(employeeId, "key-2"))
                .thenReturn(Optional.empty(), Optional.of(winner));
        when(userRepository.findById(employeeId)).thenReturn(Optional.of(user(employeeId, Role.EMPLOYEE)));
        when(expenseRepository.saveAndFlush(any(ExpenseRequest.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        CreateOutcome outcome = service.create(actor(employeeId, Role.EMPLOYEE), DINNER, "key-2");

        assertThat(outcome.replayed()).isTrue();
        assertThat(outcome.expense().id()).isEqualTo(winner.getId());
    }

    @Test
    void noKeyCreatesANewRequestEveryTime() {
        when(userRepository.findById(employeeId)).thenReturn(Optional.of(user(employeeId, Role.EMPLOYEE)));
        when(expenseRepository.saveAndFlush(any(ExpenseRequest.class))).thenAnswer(inv -> {
            ExpenseRequest e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });

        CreateOutcome first = service.create(actor(employeeId, Role.EMPLOYEE), DINNER, null);
        CreateOutcome second = service.create(actor(employeeId, Role.EMPLOYEE), DINNER, null);

        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isFalse();
        assertThat(first.expense().id()).isNotEqualTo(second.expense().id());
        verify(expenseRepository, never()).findByEmployeeIdAndIdempotencyKey(any(), any());
    }

    @Test
    void agentApproveOnlyRecordsRecommendationAndLeavesRequestPending() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));
        when(userRepository.getReferenceById(teamApproverId)).thenReturn(user(teamApproverId, Role.TEAM_APPROVER));
        AuthenticatedUser agent = new AuthenticatedUser(teamApproverId, Role.TEAM_APPROVER, ActorType.AGENT);

        ExpenseResponse result = service.approve(e.getId(), agent, "looks fine");

        assertThat(result.status()).isEqualTo(ExpenseStatus.PENDING_REVIEW);
        assertThat(e.getStatus()).isEqualTo(ExpenseStatus.PENDING_REVIEW); // the real state is not changed
        ArgumentCaptor<AuditLog> audit = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogRepository).save(audit.capture());
        assertThat(audit.getValue().getAction()).isEqualTo(AuditAction.RECOMMENDED);
        assertThat(audit.getValue().getActorType()).isEqualTo(ActorType.AGENT);
    }

    @Test
    void employeeCannotSeeAnotherEmployeesRequest() {
        ExpenseRequest e = pendingExpense(Role.TEAM_APPROVER);
        when(expenseRepository.findById(e.getId())).thenReturn(Optional.of(e));
        UUID otherEmployee = UUID.randomUUID();

        assertThatThrownBy(() -> service.getVisible(actor(otherEmployee, Role.EMPLOYEE), e.getId()))
                .isInstanceOf(NotFoundException.class);
    }
}
