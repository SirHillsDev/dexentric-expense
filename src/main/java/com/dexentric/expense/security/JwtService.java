package com.dexentric.expense.security;

import com.dexentric.expense.audit.ActorType;
import com.dexentric.expense.config.JwtProperties;
import com.dexentric.expense.user.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.UUID;

/** Creates and checks HS256-signed JWTs. Holds no state about logged-in users, so it is stateless. */
@Service
public class JwtService {

    /** A freshly issued token and the time it stops being valid. */
    public record IssuedToken(String token, Instant expiresAt) {
    }

    private final SecretKey key;
    private final Duration lifetime;

    public JwtService(JwtProperties properties) {
        this.key = Keys.hmacShaKeyFor(properties.secret().getBytes(StandardCharsets.UTF_8));
        this.lifetime = Duration.ofMinutes(properties.expiryMinutes());
    }

    /** Signs a token whose subject is the user id and which carries the role as a claim. */
    public IssuedToken issue(UUID userId, Role role) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(lifetime);
        String token = Jwts.builder()
                .subject(userId.toString())
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiresAt))
                .signWith(key, Jwts.SIG.HS256)
                .compact();
        return new IssuedToken(token, expiresAt);
    }

    /** Returns the caller if the signature and expiry are valid. Returns empty for anything else. */
    public Optional<AuthenticatedUser> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            return Optional.of(new AuthenticatedUser(
                    UUID.fromString(claims.getSubject()),
                    Role.valueOf(claims.get("role", String.class)),
                    ActorType.USER));
        } catch (JwtException | IllegalArgumentException e) {
            // Bad signature, expired, malformed, or unknown role: treat all of them as not logged in.
            return Optional.empty();
        }
    }
}
