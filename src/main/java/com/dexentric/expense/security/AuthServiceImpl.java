package com.dexentric.expense.security;

import com.dexentric.expense.common.exception.UnauthorizedException;
import com.dexentric.expense.user.User;
import com.dexentric.expense.user.UserRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** Checks email and password, then issues a JWT. Gives the same error for a wrong email and a wrong password. */
@Service
public class AuthServiceImpl implements AuthService {

    private static final String GENERIC_ERROR = "Invalid email or password";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    // A real BCrypt hash of a random value. Checked when the email is unknown, so timing does not reveal the account exists.
    private final String dummyHash;

    public AuthServiceImpl(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyHash = passwordEncoder.encode("unused-" + System.nanoTime());
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        Optional<User> found = userRepository.findByEmail(request.email());
        String hashToCheck = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hashToCheck);

        // Both failure cases return the same message and status, so the response cannot tell them apart.
        if (found.isEmpty() || !passwordMatches) {
            throw new UnauthorizedException(GENERIC_ERROR);
        }
        User user = found.get();
        JwtService.IssuedToken issued = jwtService.issue(user.getId(), user.getRole());
        return new LoginResponse(issued.token(), user.getRole(), issued.expiresAt());
    }
}
