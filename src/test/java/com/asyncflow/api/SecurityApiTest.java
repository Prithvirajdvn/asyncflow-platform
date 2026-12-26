package com.asyncflow.api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.auth.service.TokenService;
import com.asyncflow.testsupport.PostgresTestContainer;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** The security posture: what is public, what headers are sent, what is never accepted or leaked. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SecurityApiTest {

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestContainer.registerProperties(registry);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TokenService tokenService;

    @Test
    void everyEndpointExceptRegisterLoginAndHealthNeedsAToken() throws Exception {
        String[][] protectedEndpoints = {
                {"GET", "/"}, {"GET", "/error"},
                {"GET", "/api/v1/projects"}, {"POST", "/api/v1/projects"}, {"GET", "/api/v1/tasks/1"},
                {"GET", "/api/v1/tasks/1/comments"}, {"GET", "/api/v1/tasks/1/activity"},
                {"GET", "/api/v1/notifications"}, {"GET", "/api/v1/notifications/unread-count"},
                {"POST", "/api/v1/auth/logout"}, {"GET", "/api/v1/auth/me"}, {"GET", "/api/v1/admin/users"},
                {"GET", "/actuator/info"}, {"GET", "/actuator/env"}, {"GET", "/actuator/beans"},
                {"GET", "/actuator/heapdump"}};
        for (String[] endpoint : protectedEndpoints) {
            mvc.perform(request(HttpMethod.valueOf(endpoint[0]), endpoint[1]))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void healthRegisterAndLoginAreReachableWithoutAToken() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components").doesNotExist()); // no internal details for anonymous callers
        // reachable (the empty body is rejected as invalid, not as unauthenticated)
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void protectiveHeadersAreSentOnEveryResponse() throws Exception {
        mvc.perform(get("/api/v1/projects"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
    }

    @Test
    void aTokenInTheQueryStringIsNotAccepted() throws Exception {
        String token = tokenService.issue(saveUser()).value();

        mvc.perform(get("/api/v1/projects?access_token=" + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void errorResponsesNeverContainStackTracesOrClassNames() throws Exception {
        String token = tokenService.issue(saveUser()).value();

        mvc.perform(post("/api/v1/projects").header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.trace").doesNotExist())
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("com.asyncflow"))));
    }

    @Test
    void aValidTokenOfAUserWhoNoLongerExistsIsHandledCleanly() throws Exception {
        User user = saveUser();
        String token = tokenService.issue(user).value();
        userRepository.delete(user);
        userRepository.flush();

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("User no longer exists"));
    }

    private User saveUser() {
        String name = "secure" + UUID.randomUUID().toString().substring(0, 8);
        return userRepository.save(new User(name + "@example.com", name, "$2a$10$hash", Role.USER));
    }
}
