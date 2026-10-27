package com.asyncflow.auth.service;

import com.asyncflow.auth.dto.AuthResponse;
import com.asyncflow.auth.dto.LoginRequest;
import com.asyncflow.auth.dto.RegisterRequest;
import com.asyncflow.auth.entity.RevokedToken;
import com.asyncflow.auth.repository.RevokedTokenRepository;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.user.dto.UserResponse;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    /** BCrypt only uses the first 72 bytes of a password, so longer ones are rejected instead of silently cut. */
    private static final int MAX_PASSWORD_BYTES = 72;
    private static final String INVALID_CREDENTIALS = "Invalid email or password";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final RevokedTokenRepository revokedTokens;
    /** Compared against when the email is unknown, so "no such user" takes as long as "wrong password". */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder passwordEncoder,
                       TokenService tokens, RevokedTokenRepository revokedTokens) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.revokedTokens = revokedTokens;
        this.dummyHash = passwordEncoder.encode("timing-equalisation-only");
    }

    /** New accounts always get the USER role. */
    @Transactional
    public UserResponse register(RegisterRequest request) {
        if (tooLong(request.password())) {
            throw ApiException.badRequest("Password must be at most " + MAX_PASSWORD_BYTES + " bytes");
        }
        String email = normalise(request.email());
        String username = request.username().trim();
        if (users.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("Email is already registered");
        }
        if (users.existsByUsername(username)) {
            throw ApiException.conflict("Username is already taken");
        }
        User user = users.save(new User(email, username, passwordEncoder.encode(request.password()), Role.USER));
        return UserResponse.from(user);
    }

    /** Same error for an unknown email and a wrong password, so attackers cannot tell which accounts exist. */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        if (tooLong(request.password())) {
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        Optional<User> user = users.findByEmail(normalise(request.email()));
        String hash = user.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (user.isEmpty() || !passwordMatches) {
            throw ApiException.unauthorized(INVALID_CREDENTIALS);
        }
        TokenService.IssuedToken token = tokens.issue(user.get());
        return new AuthResponse(token.value(), "Bearer", token.expiresInSeconds(), UserResponse.from(user.get()));
    }

    /** Revokes only the token used for this call; the denylist entry lives until the token would have expired. */
    @Transactional
    public void logout(Jwt jwt) {
        if (jwt.getId() == null || jwt.getExpiresAt() == null) {
            throw ApiException.badRequest("Token cannot be revoked");
        }
        revokedTokens.save(new RevokedToken(jwt.getId(), jwt.getExpiresAt()));
    }

    @Transactional(readOnly = true)
    public UserResponse me(Long userId) {
        return users.findById(userId)
                .map(UserResponse::from)
                .orElseThrow(() -> ApiException.unauthorized("User no longer exists"));
    }

    private static boolean tooLong(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES;
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
