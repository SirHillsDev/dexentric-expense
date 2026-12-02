package com.dexentric.expense.security;

/** Login use case. The controller calls this; the rules live in the implementation. */
public interface AuthService {

    LoginResponse login(LoginRequest request);
}
