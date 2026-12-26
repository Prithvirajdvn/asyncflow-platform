package com.asyncflow.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.auth.service.TokenService;
import com.asyncflow.security.JwtProperties;
import com.asyncflow.testsupport.PostgresTestContainer;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/** Authentication and authorization through the real security filter chain and PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthApiTest {

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestContainer.registerProperties(registry);
    }

    private static final String PASSWORD = "Str0ngPassw0rd";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private TokenService tokenService;
    @Autowired
    private JwtEncoder jwtEncoder;
    @Autowired
    private JwtProperties jwtProperties;

    // ---------- registration ----------

    @Test
    void registerCreatesUserAndStoresOnlyAHash() throws Exception {
        String name = uniqueName("newuser");
        register("New." + name + "@Example.com", name, PASSWORD)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("new." + name + "@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        User saved = userRepository.findByEmail("new." + name + "@example.com").orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2").isNotEqualTo(PASSWORD);
        assertThat(passwordEncoder.matches(PASSWORD, saved.getPasswordHash())).isTrue();
    }

    @Test
    void duplicateEmailOrUsernameIsRejected() throws Exception {
        String name = uniqueName("dup");
        register(name + "@example.com", name, PASSWORD).andExpect(status().isCreated());

        register(name.toUpperCase() + "@EXAMPLE.COM", name + "x", PASSWORD).andExpect(status().isConflict());
        register("other-" + name + "@example.com", name, PASSWORD).andExpect(status().isConflict());
    }

    @Test
    void invalidRegistrationReturnsFieldErrors() throws Exception {
        register("not-an-email", "a b", "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    // ---------- login ----------

    @Test
    void loginReturnsATokenThatWorksOnProtectedEndpoints() throws Exception {
        User user = saveUser(uniqueName("login"), Role.USER);

        String json = login(user.getEmail(), PASSWORD)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value(user.getEmail()))
                .andExpect(jsonPath("$.user.passwordHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(json).get("accessToken").asText();

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(user.getEmail()));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameResponse() throws Exception {
        User user = saveUser(uniqueName("fail"), Role.USER);

        login(user.getEmail(), "wrong-password-1")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
        login("nobody-" + UUID.randomUUID() + "@example.com", PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    // ---------- token validation ----------

    @Test
    void missingOrGarbageTokenIsRejected() throws Exception {
        mvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/api/v1/projects").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/projects").header("Authorization", "Basic abc"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejectedEvenJustAfterExpiry() throws Exception {
        User user = saveUser(uniqueName("expired"), Role.USER);
        Instant now = Instant.now();
        String expired = craft(jwtEncoder, jwtProperties.issuer(), user.getId(), now.minusSeconds(3600), now.minusSeconds(5));

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + expired))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWithWrongIssuerOrWrongSignatureIsRejected() throws Exception {
        User user = saveUser(uniqueName("forged"), Role.USER);
        Instant now = Instant.now();
        JwtEncoder otherKey = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(
                "a-completely-different-secret-key-0123456789".getBytes(StandardCharsets.UTF_8), "HmacSHA256")));

        String wrongIssuer = craft(jwtEncoder, "someone-else", user.getId(), now, now.plusSeconds(600));
        String wrongSignature = craft(otherKey, jwtProperties.issuer(), user.getId(), now, now.plusSeconds(600));

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + wrongIssuer))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + wrongSignature))
                .andExpect(status().isUnauthorized());
    }

    // ---------- logout ----------

    @Test
    void logoutRevokesOnlyTheTokenThatWasUsed() throws Exception {
        User user = saveUser(uniqueName("logout"), Role.USER);
        String tokenA = tokenService.issue(user).value();
        String tokenB = tokenService.issue(user).value();

        mvc.perform(post("/api/v1/auth/logout").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + tokenA))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + tokenB))
                .andExpect(status().isOk());
    }

    // ---------- authorization ----------

    @Test
    void adminEndpointRequiresTheAdminRole() throws Exception {
        User normal = saveUser(uniqueName("normal"), Role.USER);
        User admin = saveUser(uniqueName("admin"), Role.ADMIN);

        mvc.perform(get("/api/v1/admin/users").header("Authorization", "Bearer " + tokenService.issue(normal).value()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        mvc.perform(get("/api/v1/admin/users").header("Authorization", "Bearer " + tokenService.issue(admin).value()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
        mvc.perform(get("/api/v1/admin/users"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyTheHealthEndpointIsPublic() throws Exception {
        User user = saveUser(uniqueName("actuator"), Role.USER);

        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/env"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/env").header("Authorization", "Bearer " + tokenService.issue(user).value()))
                .andExpect(status().isNotFound()); // not exposed at all, even when logged in
    }

    // ---------- helpers ----------

    private ResultActions register(String email, String username, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                        Map.of("email", email, "username", username, "password", password))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private User saveUser(String name, Role role) {
        return userRepository.save(new User(name + "@example.com", name, passwordEncoder.encode(PASSWORD), role));
    }

    private static String uniqueName(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8);
    }

    private String craft(JwtEncoder encoder, String issuer, Long userId, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(String.valueOf(userId))
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("roles", List.of("USER"))
                .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
    }
}
