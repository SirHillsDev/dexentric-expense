package com.dexentric.expense.agent;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.security.AuthenticatedUser;
import com.dexentric.expense.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * HTTP entry point for agents. The agent uses the caller's JWT, and this controller marks the
 * call as AGENT so the audit trail and the approval rules can tell it apart from a human action.
 */
@Tag(name = "Agent tools", description = "Deterministic tools an AI agent may call. No model runs on the server.")
@RestController
@RequestMapping("/api/agent/tools")
public class AgentToolController {

    private final ToolRegistry registry;
    private final AgentToolService agentToolService;

    public AgentToolController(ToolRegistry registry, AgentToolService agentToolService) {
        this.registry = registry;
        this.agentToolService = agentToolService;
    }

    @Operation(summary = "List the tools, with their JSON Schema for arguments")
    @GetMapping
    public List<ToolDefinition> catalogue() {
        return registry.catalogue();
    }

    @Operation(summary = "Run one tool with the given arguments. Unknown or invalid arguments return 400.")
    @PostMapping("/{name}/invoke")
    public ToolInvocationResponse invoke(@PathVariable String name, @RequestBody InvokeRequest body) {
        AuthenticatedUser caller = CurrentUser.get();
        // Same user, same role, but marked AGENT.
        AuthenticatedUser agent = new AuthenticatedUser(caller.id(), caller.role(), ActorType.AGENT);
        return new ToolInvocationResponse(name, agentToolService.invoke(name, body.arguments(), agent));
    }

    /** Body of an invoke call. arguments is validated strictly by ArgumentValidator. */
    public record InvokeRequest(Map<String, Object> arguments) {
    }

    /** The tool's name and what it returned. */
    public record ToolInvocationResponse(String tool, Object result) {
    }
}
