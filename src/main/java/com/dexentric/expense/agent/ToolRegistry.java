package com.dexentric.expense.agent;

import com.dexentric.expense.agent.ToolSpec.Field;
import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.common.exception.BadRequestException;
import com.dexentric.expense.expense.ApprovalRoutingService;
import com.dexentric.expense.expense.CreateExpenseRequest;
import com.dexentric.expense.expense.ExpenseCategory;
import com.dexentric.expense.expense.ExpenseResponse;
import com.dexentric.expense.expense.ExpenseService;
import com.dexentric.expense.expense.SupportedCurrency;
import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.user.Role;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The six tools an agent may call. Each one is a thin adapter: it converts arguments and
 * calls ExpenseService or ApprovalRoutingService. It contains no business rules of its own.
 */
@Component
public class ToolRegistry {

    private final Validator validator;
    private final List<ToolSpec> tools;

    public ToolRegistry(ExpenseService expenses, ApprovalRoutingService routing, Validator validator) {
        this.validator = validator;
        Set<Role> anyRole = EnumSet.allOf(Role.class);
        Set<Role> employeesOnly = EnumSet.of(Role.EMPLOYEE);
        Set<Role> approversOnly = EnumSet.of(Role.TEAM_APPROVER, Role.SENIOR_APPROVER);

        this.tools = List.of(
                new ToolSpec("create_expense_request",
                        "Submit a new expense request for approval. Employees only.",
                        List.of(
                                Field.text("description", "What the expense was for", true, 500),
                                Field.amount("amount", "Amount, in the given currency"),
                                Field.choice("currency", "Currency code", true, names(SupportedCurrency.class)),
                                Field.choice("category", "Expense category", true, names(ExpenseCategory.class)),
                                // Optional. A repeated call with the same key and arguments creates nothing new.
                                Field.text("idempotency_key", "Retry key: reuse it when retrying the same request", false, 100)),
                        employeesOnly,
                        (actor, a) -> expenses.create(actor, validated(new CreateExpenseRequest(
                                (String) a.get("description"),
                                (BigDecimal) a.get("amount"),
                                (String) a.get("currency"),
                                (String) a.get("category"))), (String) a.get("idempotency_key")).expense()),

                new ToolSpec("get_expense_request",
                        "Read one expense request you are allowed to see.",
                        List.of(Field.id("expense_id", "The expense request id")),
                        anyRole,
                        (actor, a) -> expenses.getVisible(actor, (UUID) a.get("expense_id"))),

                // Read-only: applies the threshold rule and reports the result. Changes nothing.
                new ToolSpec("route_for_approval",
                        "Read-only: which approver role an amount needs. Does not create anything.",
                        List.of(Field.amount("amount", "Amount to check")),
                        anyRole,
                        (actor, a) -> Map.of(
                                "amount", a.get("amount"),
                                "requiredApproverRole", routing.requiredApproverRole((BigDecimal) a.get("amount")))),

                new ToolSpec("notify_approver",
                        "Send a mock notification to the approver level for a pending expense.",
                        List.of(Field.id("expense_id", "The expense request id")),
                        anyRole,
                        (actor, a) -> expenses.notifyApprover(actor, (UUID) a.get("expense_id"))),

                // For an AGENT caller, ExpenseService records a recommendation only and the request stays PENDING_REVIEW.
                new ToolSpec("approve_expense",
                        "Approve a pending expense. When called by an agent this only records a recommendation; a human must approve.",
                        List.of(
                                Field.id("expense_id", "The expense request id"),
                                Field.text("comment", "Optional comment", false, 500)),
                        approversOnly,
                        (actor, a) -> decision(expenses.approve(
                                (UUID) a.get("expense_id"), actor, (String) a.get("comment")), actor)),

                new ToolSpec("reject_expense",
                        "Reject a pending expense. A comment is required. When called by an agent this only records a recommendation.",
                        List.of(
                                Field.id("expense_id", "The expense request id"),
                                Field.text("comment", "Why it is rejected", true, 500)),
                        approversOnly,
                        (actor, a) -> decision(expenses.reject(
                                (UUID) a.get("expense_id"), actor, (String) a.get("comment")), actor)));
    }

    /** The public catalogue, without roles or code. */
    public List<ToolDefinition> catalogue() {
        return tools.stream().map(ToolSpec::definition).toList();
    }

    public Optional<ToolSpec> find(String name) {
        return tools.stream().filter(t -> t.name().equals(name)).findFirst();
    }

    // Runs the same bean validation as the REST endpoint, so the agent gets the same rules.
    private CreateExpenseRequest validated(CreateExpenseRequest request) {
        Set<ConstraintViolation<CreateExpenseRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) {
            throw new BadRequestException(violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; ")));
        }
        return request;
    }

    // Tells the agent plainly when its decision was only recorded as a recommendation.
    private static Map<String, Object> decision(ExpenseResponse expense, AuthenticatedUser actor) {
        String message = actor.type() == ActorType.AGENT
                ? "Recommendation recorded. The expense stays PENDING_REVIEW until a human approver decides."
                : "Decision recorded.";
        return Map.of("expense", expense, "message", message);
    }

    private static <E extends Enum<E>> List<String> names(Class<E> type) {
        return Arrays.stream(type.getEnumConstants()).map(Enum::name).toList();
    }
}
