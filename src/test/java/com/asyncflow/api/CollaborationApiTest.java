package com.asyncflow.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.auth.service.TokenService;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Comments, activity history and notifications through the real HTTP layer, security and PostgreSQL. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class CollaborationApiTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private TokenService tokenService;

    private User owner;
    private User member;
    private User viewer;
    private User outsider;

    @BeforeEach
    void createUsers() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        owner = saveUser("owner" + suffix);
        member = saveUser("member" + suffix);
        viewer = saveUser("viewer" + suffix);
        outsider = saveUser("outsider" + suffix);
    }

    // ---------- comments ----------

    @Test
    void everyMemberCanCommentIncludingViewersButOutsidersCannot() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        addMember(projectId, viewer, "VIEWER");
        long taskId = createTask(projectId, Map.of("title", "Task"));
        String url = "/api/v1/tasks/" + taskId + "/comments";

        call(post(url), viewer, Map.of("body", "Looks good"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("Looks good"))
                .andExpect(jsonPath("$.author.id").value(viewer.getId()));
        call(get(url), member, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].author.username").value(viewer.getUsername()));

        call(post(url), outsider, Map.of("body", "Hello")).andExpect(status().isNotFound());
        call(get(url), outsider, null).andExpect(status().isNotFound());
    }

    @Test
    void invalidCommentsAreRejected() throws Exception {
        long projectId = createProject();
        long taskId = createTask(projectId, Map.of("title", "Task"));
        String url = "/api/v1/tasks/" + taskId + "/comments";

        call(post(url), owner, Map.of("body", "   "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[0].field").value("body"));
        call(post(url), owner, Map.of("body", "x".repeat(5001))).andExpect(status().isBadRequest());
        call(post("/api/v1/tasks/999999999/comments"), owner, Map.of("body", "Hi")).andExpect(status().isNotFound());
    }

    @Test
    void commentsAreListedOldestFirstAndPaged() throws Exception {
        long projectId = createProject();
        long taskId = createTask(projectId, Map.of("title", "Task"));
        String url = "/api/v1/tasks/" + taskId + "/comments";
        for (String text : new String[] {"first", "second", "third"}) {
            call(post(url), owner, Map.of("body", text)).andExpect(status().isCreated());
        }

        call(get(url + "?size=2&page=0"), owner, null)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content[0].body").value("first"))
                .andExpect(jsonPath("$.content[1].body").value("second"));
        call(get(url + "?size=2&page=1"), owner, null)
                .andExpect(jsonPath("$.content[0].body").value("third"));
    }

    // ---------- activity history ----------

    @Test
    void activityRecordsTheTaskLifecycleNewestFirst() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        long taskId = createTask(projectId, Map.of("title", "Task", "assigneeId", member.getId()));
        call(patch("/api/v1/tasks/" + taskId), owner, Map.of("version", 0, "status", "IN_PROGRESS", "priority", "HIGH"))
                .andExpect(status().isOk());
        call(post("/api/v1/tasks/" + taskId + "/comments"), member, Map.of("body", "On it"))
                .andExpect(status().isCreated());
        String url = "/api/v1/tasks/" + taskId + "/activity";

        // created, assigned, status changed, priority changed, comment added
        call(get(url), owner, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.content[0].action").value("COMMENT_ADDED"))
                .andExpect(jsonPath("$.content[0].actor.id").value(member.getId()))
                .andExpect(jsonPath("$.content[?(@.action=='STATUS_CHANGED')].details").value("TODO -> IN_PROGRESS"))
                .andExpect(jsonPath("$.content[?(@.action=='PRIORITY_CHANGED')].details").value("MEDIUM -> HIGH"))
                .andExpect(jsonPath("$.content[?(@.action=='TASK_ASSIGNED')].details")
                        .value("Assigned to " + member.getUsername()))
                .andExpect(jsonPath("$.content[?(@.action=='TASK_CREATED')].details").value("Task"));

        // a request that changes nothing writes nothing
        call(patch("/api/v1/tasks/" + taskId), owner, Map.of("version", 1, "status", "IN_PROGRESS"))
                .andExpect(status().isOk());
        call(get(url), owner, null).andExpect(jsonPath("$.totalElements").value(5));
    }

    @Test
    void outsidersCannotReadActivity() throws Exception {
        long projectId = createProject();
        long taskId = createTask(projectId, Map.of("title", "Task"));

        call(get("/api/v1/tasks/" + taskId + "/activity"), outsider, null).andExpect(status().isNotFound());
    }

    // ---------- notifications ----------

    @Test
    void notificationsFollowTheRecipientRulesAndStayPrivate() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        addMember(projectId, viewer, "VIEWER");

        // owner creates a task assigned to member: only member is notified
        long taskId = createTask(projectId, Map.of("title", "Task", "assigneeId", member.getId()));
        expectUnread(member, 1);
        expectUnread(owner, 0);
        expectUnread(viewer, 0);

        // member completes it: creator (owner) is notified, the actor (member) is not
        call(patch("/api/v1/tasks/" + taskId), member, Map.of("version", 0, "status", "COMPLETED"))
                .andExpect(status().isOk());
        expectUnread(owner, 1);
        expectUnread(member, 1);

        // viewer comments: assignee (member) and creator (owner) are notified
        call(post("/api/v1/tasks/" + taskId + "/comments"), viewer, Map.of("body", "Nice work"))
                .andExpect(status().isCreated());
        expectUnread(member, 2);
        expectUnread(owner, 2);
        expectUnread(viewer, 0);
        expectUnread(outsider, 0);

        // member sees newest first
        String json = call(get("/api/v1/notifications"), member, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].type").value("COMMENT_ADDED"))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andExpect(jsonPath("$.content[1].type").value("TASK_ASSIGNED"))
                .andReturn().getResponse().getContentAsString();
        long newestId = objectMapper.readTree(json).get("content").get(0).get("id").asLong();

        // someone else cannot touch it; the owner can mark their own
        call(patch("/api/v1/notifications/" + newestId + "/read"), owner, null).andExpect(status().isNotFound());
        call(patch("/api/v1/notifications/" + newestId + "/read"), member, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        call(patch("/api/v1/notifications/" + newestId + "/read"), member, null).andExpect(status().isOk());

        expectUnread(member, 1);
        call(get("/api/v1/notifications?unreadOnly=true"), member, null)
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("TASK_ASSIGNED"));
        call(get("/api/v1/notifications"), outsider, null)
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void notificationEndpointsRequireAToken() throws Exception {
        mvc.perform(get("/api/v1/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/notifications/unread-count")).andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/notifications/1/read")).andExpect(status().isUnauthorized());
    }

    // ---------- helpers ----------

    private void expectUnread(User user, int expected) throws Exception {
        call(get("/api/v1/notifications/unread-count"), user, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(expected));
    }

    private User saveUser(String name) {
        return userRepository.save(new User(name + "@example.com", name, "$2a$10$hash", Role.USER));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, User actor, Object body) throws Exception {
        request.header("Authorization", "Bearer " + tokenService.issue(actor).value());
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private long createProject() throws Exception {
        return idOf(call(post("/api/v1/projects"), owner, Map.of("name", "Alpha")).andExpect(status().isCreated()));
    }

    private void addMember(long projectId, User who, String role) throws Exception {
        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", who.getEmail(), "role", role)).andExpect(status().isCreated());
    }

    private long createTask(long projectId, Map<String, Object> body) throws Exception {
        return idOf(call(post("/api/v1/projects/" + projectId + "/tasks"), owner, body).andExpect(status().isCreated()));
    }

    private long idOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }
}
