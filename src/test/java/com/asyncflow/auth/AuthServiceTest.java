package com.asyncflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.auth.dto.AuthResponse;
import com.asyncflow.auth.dto.LoginRequest;
import com.asyncflow.auth.dto.RegisterRequest;
import com.asyncflow.auth.entity.RevokedToken;
import com.asyncflow.auth.repository.RevokedTokenRepository;
import com.asyncflow.auth.service.AuthService;
import com.asyncflow.auth.service.TokenService;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.util.ReflectionTestUtils;

/** Unit tests: a real BCrypt encoder (low cost, so it is fast) and mocked repositories. */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository users;
    @Mock
    private RevokedTokenRepository revokedTokens;
    @Mock
    private TokenService tokens;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private AuthService service;

    @BeforeEach
    void setUp() {
        service = new AuthService(users, encoder, tokens, revokedTokens);
    }

    @Test
    void registerNormalisesEmailAndStoresOnlyTheHash() {
        when(users.existsByEmailIgnoreCase("alice@example.com")).thenReturn(false);
        when(users.existsByUsername("alice")).thenReturn(false);
        when(users.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.register(new RegisterRequest("  Alice@Example.com ", "alice", "Str0ngPassw0rd"));

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(users).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("alice@example.com");
        assertThat(saved.getValue().getRole()).isEqualTo(Role.USER);
        assertThat(saved.getValue().getPasswordHash()).isNotEqualTo("Str0ngPassw0rd");
        assertThat(encoder.matches("Str0ngPassw0rd", saved.getValue().getPasswordHash())).isTrue();
    }

    @Test
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmailIgnoreCase("alice@example.com")).thenReturn(true);

        assertThatThrownBy(() -> service.register(new RegisterRequest("alice@example.com", "alice", "Str0ngPassw0rd")))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.CONFLICT);
        verify(users, never()).save(any());
    }

    @Test
    void registerRejectsPasswordLongerThan72Bytes() {
        String tooLong = "a".repeat(73);

        assertThatThrownBy(() -> service.register(new RegisterRequest("alice@example.com", "alice", tooLong)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void loginWithWrongPasswordIsUnauthorized() {
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(userWithPassword("right-password")));

        assertThatThrownBy(() -> service.login(new LoginRequest("alice@example.com", "wrong-password")))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.UNAUTHORIZED)
                .hasMessage("Invalid email or password");
    }

    @Test
    void loginWithUnknownEmailGivesTheSameError() {
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.login(new LoginRequest("nobody@example.com", "whatever123")))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.UNAUTHORIZED)
                .hasMessage("Invalid email or password");
    }

    @Test
    void loginWithCorrectPasswordReturnsTokenAndProfile() {
        User user = userWithPassword("right-password");
        when(users.findByEmail("alice@example.com")).thenReturn(Optional.of(user));
        when(tokens.issue(user)).thenReturn(new TokenService.IssuedToken("jwt-value", Instant.now().plusSeconds(900), 900));

        AuthResponse response = service.login(new LoginRequest(" Alice@Example.com", "right-password"));

        assertThat(response.accessToken()).isEqualTo("jwt-value");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900);
        assertThat(response.user().email()).isEqualTo("alice@example.com");
    }

    @Test
    void logoutStoresTheTokenIdUntilItExpires() {
        Instant expiresAt = Instant.now().plusSeconds(600);
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256").subject("1").jti("token-id-1")
                .issuedAt(Instant.now()).expiresAt(expiresAt).build();

        service.logout(jwt);

        ArgumentCaptor<RevokedToken> saved = ArgumentCaptor.forClass(RevokedToken.class);
        verify(revokedTokens).save(saved.capture());
        assertThat(saved.getValue().getJti()).isEqualTo("token-id-1");
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(expiresAt);
    }

    private User userWithPassword(String password) {
        User user = new User("alice@example.com", "alice", encoder.encode(password), Role.USER);
        ReflectionTestUtils.setField(user, "id", 7L);
        return user;
    }
}
