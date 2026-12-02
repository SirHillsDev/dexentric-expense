package com.dexentric.expense.security;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.common.exception.UnauthorizedException;
import com.dexentric.expense.user.Role;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

/** Builds the AuthenticatedUser for the current request from the SecurityContext. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** Returns the caller, or throws UnauthorizedException (401) if no valid token was sent. */
    public static AuthenticatedUser get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            throw new UnauthorizedException("Authentication required");
        }
        // The filter stored the role as a ROLE_ authority. Find it and strip the prefix.
        Role role = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> Role.valueOf(a.substring("ROLE_".length())))
                .findFirst()
                .orElseThrow(() -> new UnauthorizedException("Authentication required"));
        return new AuthenticatedUser(UUID.fromString(auth.getName()), role, ActorType.USER);
    }
}
