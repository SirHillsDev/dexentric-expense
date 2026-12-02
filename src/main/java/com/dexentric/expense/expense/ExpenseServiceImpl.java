package com.dexentric.expense.expense;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.audit.AuditAction;
import com.dexentric.expense.audit.AuditLog;
import com.dexentric.expense.audit.AuditResponse;
import com.dexentric.expense.audit.AuditLogRepository;
import com.dexentric.expense.common.exception.BadRequestException;
import com.dexentric.expense.common.exception.ConflictException;
import com.dexentric.expense.common.exception.ForbiddenException;
import com.dexentric.expense.common.exception.NotFoundException;
import com.dexentric.expense.common.notification.NotificationService;
import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.user.Role;
import com.dexentric.expense.user.User;
import com.dexentric.expense.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * All expense business rules live here: routing, visibility, decision checks, and audit rows.
 * Controllers only translate HTTP to these calls.
 */
@Service
@RequiredArgsConstructor
public class ExpenseServiceImpl implements ExpenseService {

    private final ExpenseRequestRepository expenseRepository;
    private final AuditLogRepository auditLogRepository;
    private final UserRepository userRepository;
    private final ApprovalRoutingService approvalRouting;
    private final NotificationService notificationService;
    // Used instead of @Transactional on create(), so the race retry can start a new transaction.
    private final TransactionTemplate transactionTemplate;

    /**
     * Creates a request, or replays the original when the client sends the same Idempotency-Key again.
     * Same key and same request: returns the original, with no new rows (replayed = true).
     * Same key and a different request: 409. No key: always creates a new request.
     */
    @Override
    public CreateOutcome create(AuthenticatedUser actor, CreateExpenseRequest request, String idempotencyKey) {
        if (idempotencyKey != null && (idempotencyKey.isBlank() || idempotencyKey.length() > 100)) {
            throw new BadRequestException("Idempotency-Key must be 1 to 100 characters");
        }
        try {
            return transactionTemplate.execute(status -> createOrReplay(actor, request, idempotencyKey));
        } catch (DataIntegrityViolationException raceLost) {
            // Two requests with the same key raced, and the other one committed first.
            // This transaction was rolled back, so retry once in a new one: the winner's row is now visible.
            if (idempotencyKey == null) {
                throw raceLost;
            }
            return transactionTemplate.execute(status -> createOrReplay(actor, request, idempotencyKey));
        }
    }

    // One transaction: check for a retry, otherwise save as PENDING_REVIEW, route, and write SUBMITTED and ROUTED.
    private CreateOutcome createOrReplay(AuthenticatedUser actor, CreateExpenseRequest request, String key) {
        String hash = requestHash(request);
        if (key != null) {
            Optional<ExpenseRequest> existing = expenseRepository.findByEmployeeIdAndIdempotencyKey(actor.id(), key);
            if (existing.isPresent()) {
                if (hash.equals(existing.get().getRequestHash())) {
                    return new CreateOutcome(ExpenseResponse.from(existing.get()), true);
                }
                throw new ConflictException("Idempotency-Key was already used with a different request");
            }
        }

        User employee = userRepository.findById(actor.id())
                .orElseThrow(() -> new NotFoundException("User not found"));

        ExpenseRequest expense = new ExpenseRequest();
        expense.setEmployee(employee);
        expense.setDescription(request.description());
        expense.setAmount(request.amount());
        expense.setCurrency(request.currency());
        expense.setCategory(request.category());
        expense.setStatus(ExpenseStatus.PENDING_REVIEW);
        expense.setRequiredApproverRole(approvalRouting.requiredApproverRole(request.amount()));
        expense.setIdempotencyKey(key);
        expense.setRequestHash(hash);
        // Flush now, not at commit, so a unique-index clash on the key is raised here and can be retried.
        expenseRepository.saveAndFlush(expense);

        audit(expense, actor, AuditAction.SUBMITTED, null, ExpenseStatus.PENDING_REVIEW, "Submitted");
        audit(expense, actor, AuditAction.ROUTED, ExpenseStatus.PENDING_REVIEW, ExpenseStatus.PENDING_REVIEW,
                "Routed to " + expense.getRequiredApproverRole());

        notificationService.notifyApprover(expense.getId(), expense.getRequiredApproverRole());
        return new CreateOutcome(ExpenseResponse.from(expense), false);
    }

    /**
     * SHA-256 of the normalised request, so cosmetic differences do not count as a new request:
     * the description is trimmed, and the amount ignores trailing zeros (250 and 250.00 are the same).
     * The description is length-prefixed so that different field splits cannot give the same string.
     */
    static String requestHash(CreateExpenseRequest r) {
        String description = r.description().trim();
        String canonical = description.length() + ":" + description
                + "|" + r.amount().stripTrailingZeros().toPlainString()
                + "|" + r.currency() + "|" + r.category();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /** Own requests, plus, for approvers, pending requests they can decide and requests they already decided. */
    @Override
    @Transactional(readOnly = true)
    public List<ExpenseResponse> listVisible(AuthenticatedUser actor, ExpenseStatus status) {
        // A map keyed by id removes duplicates when a request matches more than one query.
        Map<UUID, ExpenseRequest> visible = new LinkedHashMap<>();
        for (ExpenseRequest e : expenseRepository.findByEmployeeIdOrderByCreatedAtDesc(actor.id())) {
            visible.put(e.getId(), e);
        }
        for (Role required : Role.values()) {
            if (approvalRouting.canDecide(actor.role(), required)) {
                for (ExpenseRequest e : expenseRepository.findByStatusAndRequiredApproverRole(
                        ExpenseStatus.PENDING_REVIEW, required)) {
                    visible.put(e.getId(), e);
                }
            }
        }
        for (ExpenseRequest e : expenseRepository.findByDecidedById(actor.id())) {
            visible.put(e.getId(), e);
        }
        return visible.values().stream()
                .filter(e -> status == null || e.getStatus() == status)
                .sorted(Comparator.comparing(ExpenseRequest::getCreatedAt).reversed())
                .map(ExpenseResponse::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ExpenseResponse getVisible(AuthenticatedUser actor, UUID id) {
        ExpenseRequest expense = findOrNotFound(id);
        // Returns 404, not 403, so callers cannot tell that someone else's request exists.
        if (!canView(actor, expense)) {
            throw new NotFoundException("Expense not found");
        }
        return ExpenseResponse.from(expense);
    }

    /** Sends the mock notification. Only for pending requests the caller can see. */
    @Override
    @Transactional(readOnly = true)
    public ExpenseResponse notifyApprover(AuthenticatedUser actor, UUID id) {
        ExpenseRequest expense = findOrNotFound(id);
        if (!canView(actor, expense)) {
            throw new NotFoundException("Expense not found");
        }
        if (expense.getStatus() != ExpenseStatus.PENDING_REVIEW) {
            throw new ConflictException("Only pending expenses can be sent to approvers");
        }
        notificationService.notifyApprover(expense.getId(), expense.getRequiredApproverRole());
        return ExpenseResponse.from(expense);
    }

    /** Returns the audit rows for a request. Uses the same visibility rule as getVisible. */
    @Override
    @Transactional(readOnly = true)
    public List<AuditResponse> getAudit(AuthenticatedUser actor, UUID id) {
        ExpenseRequest expense = findOrNotFound(id);
        if (!canView(actor, expense)) {
            throw new NotFoundException("Expense not found");
        }
        return auditLogRepository.findByExpenseIdOrderByCreatedAtAsc(id).stream()
                .map(AuditResponse::from)
                .toList();
    }

    /** Approves a pending request. Checks run in the order documented on decide(). */
    @Override
    @Transactional(noRollbackFor = ForbiddenException.class) // keep the APPROVAL_DENIED row when we throw
    public ExpenseResponse approve(UUID id, AuthenticatedUser actor, String comment) {
        return decide(id, actor, ExpenseStatus.APPROVED, comment);
    }

    /** Rejects a pending request. Same checks as approve, plus a required comment. */
    @Override
    @Transactional(noRollbackFor = ForbiddenException.class)
    public ExpenseResponse reject(UUID id, AuthenticatedUser actor, String comment) {
        return decide(id, actor, ExpenseStatus.REJECTED, comment);
    }

    /**
     * Shared approve/reject logic. Checks in this order:
     * 1. request must be PENDING_REVIEW, otherwise 409;
     * 2. actor's role must be able to decide this request, otherwise 403 and an APPROVAL_DENIED row;
     * 3. actor must not be the request's own employee, otherwise 403 and an APPROVAL_DENIED row;
     * 4. a rejection must have a non-blank comment, otherwise 400.
     */
    private ExpenseResponse decide(UUID id, AuthenticatedUser actor, ExpenseStatus target, String comment) {
        ExpenseRequest expense = findOrNotFound(id);

        if (expense.getStatus() != ExpenseStatus.PENDING_REVIEW) {
            throw new ConflictException("Expense is already " + expense.getStatus());
        }
        if (!approvalRouting.canDecide(actor.role(), expense.getRequiredApproverRole())) {
            String reason = "Role " + actor.role() + " cannot decide a request that requires "
                    + expense.getRequiredApproverRole();
            audit(expense, actor, AuditAction.APPROVAL_DENIED, ExpenseStatus.PENDING_REVIEW, null, reason);
            throw new ForbiddenException(reason);
        }
        if (expense.getEmployee().getId().equals(actor.id())) {
            String reason = "You cannot decide your own expense";
            audit(expense, actor, AuditAction.APPROVAL_DENIED, ExpenseStatus.PENDING_REVIEW, null, reason);
            throw new ForbiddenException(reason);
        }
        if (target == ExpenseStatus.REJECTED && (comment == null || comment.isBlank())) {
            throw new BadRequestException("A comment is required when rejecting an expense");
        }

        // AGENT RULE: an agent may only recommend. The checks above (permissions, limits,
        // state) were enforced by deterministic code; the model never decides. The status
        // stays PENDING_REVIEW and a human must call POST /approve or /reject as a USER.
        if (actor.type() == ActorType.AGENT) {
            audit(expense, actor, AuditAction.RECOMMENDED, ExpenseStatus.PENDING_REVIEW, ExpenseStatus.PENDING_REVIEW,
                    "Agent recommends " + target + (comment == null || comment.isBlank() ? "" : ": " + comment));
            return ExpenseResponse.from(expense);
        }

        expense.setStatus(target);
        expense.setDecidedBy(userRepository.getReferenceById(actor.id()));
        expense.setDecidedAt(LocalDateTime.now());
        expense.setDecisionComment(comment);

        AuditAction action = target == ExpenseStatus.APPROVED ? AuditAction.APPROVED : AuditAction.REJECTED;
        audit(expense, actor, action, ExpenseStatus.PENDING_REVIEW, target, comment);
        return ExpenseResponse.from(expense);
    }

    private ExpenseRequest findOrNotFound(UUID id) {
        return expenseRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Expense not found"));
    }

    // The employee always sees their own. Approvers see pending requests they can decide, and ones they decided.
    private boolean canView(AuthenticatedUser actor, ExpenseRequest expense) {
        if (expense.getEmployee().getId().equals(actor.id())) {
            return true;
        }
        if (expense.getDecidedBy() != null && expense.getDecidedBy().getId().equals(actor.id())) {
            return true;
        }
        return expense.getStatus() == ExpenseStatus.PENDING_REVIEW
                && approvalRouting.canDecide(actor.role(), expense.getRequiredApproverRole());
    }

    // Writes one audit row. It joins the surrounding transaction, so it commits or rolls back with the change.
    private void audit(ExpenseRequest expense, AuthenticatedUser actor, AuditAction action,
                       ExpenseStatus from, ExpenseStatus to, String comment) {
        AuditLog log = new AuditLog();
        log.setExpense(expense);
        log.setActor(userRepository.getReferenceById(actor.id()));
        log.setActorType(actor.type());
        log.setAction(action);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setComment(comment);
        auditLogRepository.save(log);
    }
}
