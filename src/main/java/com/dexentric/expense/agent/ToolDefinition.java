package com.dexentric.expense.agent;

import java.util.Map;

/**
 * One entry in the tool catalogue, in the shape LLM function-calling systems expect:
 * a name, a description, and a JSON Schema for the arguments. Contains no code and no roles.
 */
public record ToolDefinition(String name, String description, Map<String, Object> inputSchema) {
}
