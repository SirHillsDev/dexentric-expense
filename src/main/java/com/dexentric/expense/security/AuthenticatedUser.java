package com.dexentric.expense.security;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.user.Role;

import java.util.UUID;

/**
 * Who is performing an action. Built from the JWT by the REST layer,
 * or passed in by an agent tool. The services only ever see this record.
 *
 * @param id   the user's id
 * @param role the user's role, used for approval rules
 * @param type USER for a person in the UI, AGENT for an automated tool acting for that user
 */
public record AuthenticatedUser(UUID id, Role role, ActorType type) {
}
