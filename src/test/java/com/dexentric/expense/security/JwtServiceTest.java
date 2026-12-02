package com.dexentric.expense.security;

import com.dexentric.expense.config.JwtProperties;
import com.dexentric.expense.user.Role;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String SECRET = "test-only-secret-0123456789abcdef-xyz"; // 39 bytes

    private final JwtService jwt = new JwtService(new JwtProperties(SECRET, 60));

    @Test
    void issuedTokenParsesBackToSameUserAndRole() {
        UUID id = UUID.randomUUID();
        JwtService.IssuedToken issued = jwt.issue(id, Role.TEAM_APPROVER);

        AuthenticatedUser parsed = jwt.parse(issued.token()).orElseThrow();

        assertThat(parsed.id()).isEqualTo(id);
        assertThat(parsed.role()).isEqualTo(Role.TEAM_APPROVER);
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwt.issue(UUID.randomUUID(), Role.EMPLOYEE).token();
        String tampered = token.substring(0, token.length() - 2) + (token.endsWith("A") ? "B" : "A");

        assertThat(jwt.parse(tampered)).isEmpty();
    }

    @Test
    void expiredTokenIsRejected() {
        JwtService expired = new JwtService(new JwtProperties(SECRET, -1)); // lifetime already over
        String token = expired.issue(UUID.randomUUID(), Role.EMPLOYEE).token();

        assertThat(jwt.parse(token)).isEmpty();
    }

    @Test
    void garbageIsRejected() {
        assertThat(jwt.parse("not-a-jwt")).isEmpty();
    }

    @Test
    void secretShorterThan32BytesFailsAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("too-short", 60))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }
}
