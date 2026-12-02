package com.dexentric.expense.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;

/**
 * Binds "jwt.*" from application.yml.
 *
 * @param secret        signing key from JWT_SECRET; must be at least 32 bytes (HS256)
 * @param expiryMinutes token lifetime from JWT_EXPIRY_MINUTES
 */
@ConfigurationProperties(prefix = "jwt")
public record JwtProperties(String secret, long expiryMinutes) {

    // Runs at startup. A weak or missing secret stops the app before it accepts any traffic.
    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be set and at least 32 bytes long");
        }
    }
}
