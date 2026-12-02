package com.dexentric.expense.expense;

import com.dexentric.expense.audit.AuditResponse;
import com.dexentric.expense.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * HTTP layer for expenses. @PreAuthorize checks the coarse role (who may call this at all).
 * The fine-grained rules (which request, which approver level, not your own) stay in ExpenseService.
 */
@Tag(name = "Expenses", description = "Submit expenses, review them, and read the audit trail")
@RestController
@RequestMapping("/api/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;

    public ExpenseController(ExpenseService expenseService) {
        this.expenseService = expenseService;
    }

    @Operation(summary = "Submit an expense (employees only). Send Idempotency-Key to make retries safe.",
            description = "201 for a new expense. 200 when the same key and the same body were sent before "
                    + "(returns the original). 409 when the key was used with a different body.")
    @PostMapping
    @PreAuthorize("hasRole('EMPLOYEE')")
    public ResponseEntity<ExpenseResponse> create(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateExpenseRequest request) {
        CreateOutcome outcome = expenseService.create(CurrentUser.get(), request, idempotencyKey);
        HttpStatus status = outcome.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(outcome.expense());
    }

    @Operation(summary = "List the expenses you can see, optionally filtered by status")
    @GetMapping
    public List<ExpenseResponse> list(@RequestParam(required = false) ExpenseStatus status) {
        return expenseService.listVisible(CurrentUser.get(), status);
    }

    @Operation(summary = "Get one expense. Returns 404 if you cannot see it.")
    @GetMapping("/{id}")
    public ExpenseResponse get(@PathVariable UUID id) {
        return expenseService.getVisible(CurrentUser.get(), id);
    }

    @Operation(summary = "Approve a pending expense (approvers only)")
    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAnyRole('TEAM_APPROVER','SENIOR_APPROVER')")
    public ExpenseResponse approve(@PathVariable UUID id, @RequestBody(required = false) DecisionRequest body) {
        return expenseService.approve(id, CurrentUser.get(), body == null ? null : body.comment());
    }

    @Operation(summary = "Reject a pending expense with a comment (approvers only)")
    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAnyRole('TEAM_APPROVER','SENIOR_APPROVER')")
    public ExpenseResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest body) {
        return expenseService.reject(id, CurrentUser.get(), body.comment());
    }

    @Operation(summary = "Audit trail of an expense, oldest first (owner or an approver who can see it)")
    @GetMapping("/{id}/audit")
    public List<AuditResponse> audit(@PathVariable UUID id) {
        return expenseService.getAudit(CurrentUser.get(), id);
    }
}
