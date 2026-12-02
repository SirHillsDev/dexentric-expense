package com.dexentric.expense.security;

import com.dexentric.expense.common.exception.UnauthorizedException;
import com.dexentric.expense.config.JwtProperties;
import com.dexentric.expense.user.Role;
import com.dexentric.expense.user.User;
import com.dexentric.expense.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceImplTest {

    @Mock UserRepository userRepository;

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final JwtService jwt = new JwtService(new JwtProperties("test-only-secret-0123456789abcdef-xyz", 60));
    private AuthServiceImpl service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AuthServiceImpl(userRepository, encoder, jwt);
        User user = new User();
        user.setId(userId);
        user.setEmail("employee@example.com");
        user.setRole(Role.EMPLOYEE);
        user.setPasswordHash(encoder.encode("Password123!"));
        // lenient: the unknown-email test does not use this stub.
        lenient().when(userRepository.findByEmail("employee@example.com")).thenReturn(Optional.of(user));
    }

    @Test
    void correctPasswordReturnsTokenRoleAndExpiry() {
        LoginResponse response = service.login(new LoginRequest("employee@example.com", "Password123!"));

        assertThat(response.token()).isNotBlank();
        assertThat(response.role()).isEqualTo(Role.EMPLOYEE);
        assertThat(response.expiresAt()).isAfter(Instant.now());
        assertThat(jwt.parse(response.token()).orElseThrow().id()).isEqualTo(userId);
    }

    @Test
    void wrongPasswordGivesGenericError() {
        assertThatThrownBy(() -> service.login(new LoginRequest("employee@example.com", "wrong")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }

    @Test
    void unknownEmailGivesSameGenericError() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("nobody@example.com", "Password123!")))
                .isInstanceOf(UnauthorizedException.class)
                .hasMessage("Invalid email or password");
    }
}
