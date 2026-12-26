package com.asyncflow.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.auth.service.TokenService;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.testsupport.PostgresTestContainer;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Base for tests that need REAL commits. Notifications are created after the transaction commits, so a test
 * that wraps everything in a never-committed transaction (like the other API tests) can never see them.
 * These tests therefore commit for real and delete everything they created in @AfterEach.
 * Subclasses add the Spring Boot test annotations.
 */
abstract class CommittingApiTestSupport {

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestContainer.registerProperties(registry);
    }

    @Autowired
    protected MockMvc mvc;
    @Autowired
    protected ObjectMapper objectMapper;
    @Autowired
    protected UserRepository userRepository;
    @Autowired
    protected NotificationRepository notificationRepository;
    @Autowired
    protected TokenService tokenService;
    @Autowired
    protected JdbcTemplate jdbc;

    protected User owner;
    protected User member;
    protected User viewer;
    protected User outsider;

    private final List<Long> createdUserIds = new ArrayList<>();

    @BeforeEach
    void createUsers() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = saveUser("owner" + suffix);
        member = saveUser("member" + suffix);
        viewer = saveUser("viewer" + suffix);
        outsider = saveUser("outsider" + suffix);
    }

    /** Deleting the projects removes their tasks, members, comments and history; deleting users removes their notifications. */
    @AfterEach
    void deleteTestData() {
        for (Long id : createdUserIds) {
            jdbc.update("delete from projects where owner_id = ?", id);
        }
        for (Long id : createdUserIds) {
            jdbc.update("delete from users where id = ?", id);
        }
    }

    protected User saveUser(String name) {
        User user = userRepository.save(new User(name + "@example.com", name, "$2a$10$hash", Role.USER));
        createdUserIds.add(user.getId());
        return user;
    }

    protected ResultActions call(MockHttpServletRequestBuilder request, User actor, Object body) throws Exception {
        request.header("Authorization", "Bearer " + tokenService.issue(actor).value());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    protected long createProject() throws Exception {
        return idOf(call(post("/api/v1/projects"), owner, Map.of("name", "Alpha")).andExpect(status().isCreated()));
    }

    protected void addMember(long projectId, User who, String role) throws Exception {
        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", who.getEmail(), "role", role)).andExpect(status().isCreated());
    }

    protected long createTask(long projectId, Map<String, Object> body) throws Exception {
        return idOf(call(post("/api/v1/projects/" + projectId + "/tasks"), owner, body).andExpect(status().isCreated()));
    }

    protected long idOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    protected long unreadCount(User user) {
        return notificationRepository.countByRecipientIdAndReadAtIsNull(user.getId());
    }

    protected static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS); // the timeout guarantees a stuck test cannot hang a pool thread forever
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
