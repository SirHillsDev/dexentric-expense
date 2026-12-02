package com.dexentric.expense.security;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

/** Body of POST /api/auth/login. */
public record LoginRequest(@NotBlank @Email String email, @NotBlank String password) {
}
