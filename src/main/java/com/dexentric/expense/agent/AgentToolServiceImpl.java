package com.dexentric.expense.agent;

import com.dexentric.expense.common.exception.BadRequestException;
import com.dexentric.expense.common.exception.ForbiddenException;
import com.dexentric.expense.expense.ExpenseResponse;
import com.dexentric.expense.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;

/**
 * Dispatches a tool call. Every call is logged to the audit trail, whether it succeeds or fails.
 * Permissions and limits are enforced by deterministic code here and in ExpenseService, never by the model.
 */
@Service
@RequiredArgsConstructor
public class AgentToolServiceImpl implements AgentToolService {

    private final ToolRegistry registry;
    private final ArgumentValidator argumentValidator;
    private final ToolAuditRecorder auditRecorder;
    private final JsonMapper jsonMapper;

    @Override
    public Object invoke(String toolName, Map<String, Object> arguments, AuthenticatedUser actor) {
        Map<String, Object> raw = arguments == null ? Map.of() : arguments;
        String argumentsJson = jsonMapper.writeValueAsString(raw);
        UUID expenseId = null;
        try {
            ToolSpec tool = registry.find(toolName)
                    .orElseThrow(() -> new BadRequestException("Unknown tool: " + toolName));

            // Coarse role check. ExpenseService repeats the fine-grained rules.
            if (!tool.allowedRoles().contains(actor.role())) {
                throw new ForbiddenException("Your role cannot use the tool " + toolName);
            }

            Map<String, Object> args = argumentValidator.validate(tool, raw);
            expenseId = (UUID) args.get("expense_id");
            Object result = tool.handler().handle(actor, args);

            // For create, the new expense's id is only known from the result.
            if (expenseId == null && result instanceof ExpenseResponse created) {
                expenseId = created.id();
            }
            auditRecorder.record(expenseId, actor, toolName, "SUCCESS", argumentsJson);
            return result;
        } catch (RuntimeException ex) {
            // Log the failure too, then rethrow so the caller gets the normal error response.
            auditRecorder.record(expenseId, actor, toolName, "FAILED: " + ex.getMessage(), argumentsJson);
            throw ex;
        }
    }
}
