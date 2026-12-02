package com.dexentric.expense.agent;

import com.dexentric.expense.security.AuthenticatedUser;

import java.util.Map;

/** Runs one agent tool call: check the tool, check the arguments, run it, and log it. */
public interface AgentToolService {

    /** Returns the tool's result. Throws 400 (unknown tool or bad arguments), 403, 404, or 409. */
    Object invoke(String toolName, Map<String, Object> arguments, AuthenticatedUser actor);
}
