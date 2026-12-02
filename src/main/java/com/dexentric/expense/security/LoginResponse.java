package com.dexentric.expense.security;

import com.dexentric.expense.user.Role;

import java.time.Instant;

/** Body returned after a successful login. The client sends the token as "Authorization: Bearer ...". */
public record LoginResponse(String token, Role role, Instant expiresAt) {
}
