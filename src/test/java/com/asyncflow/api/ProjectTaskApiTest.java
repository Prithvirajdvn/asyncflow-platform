package com.asyncflow.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.auth.service.TokenService;
import com.asyncflow.testsupport.PostgresTestContainer;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/**
 * End-to-end API tests: real controllers, services, error handling and PostgreSQL.
 * The test transaction is rolled back after each test, so no data is left behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ProjectTaskApiTest {

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestContainer.registerProperties(registry);
    }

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

    // ---------- authentication and validation ----------

    @Test
    void requestWithoutTokenIsUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/projects"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void blankProjectNameReturnsFieldErrors() throws Exception {
        call(post("/api/v1/projects"), owner, Map.of("name", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"));
    }

    @Test
    void malformedJsonReturnsBadRequest() throws Exception {
        mvc.perform(post("/api/v1/projects").header("Authorization", "Bearer " + tokenService.issue(owner).value())
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownPathReturnsNotFoundJson() throws Exception {
        call(get("/api/v1/does-not-exist"), owner, null)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    // ---------- projects ----------

    @Test
    void creatorBecomesOwnerAndSeesProjectInTheirList() throws Exception {
        long projectId = createProject(owner, "Alpha");

        call(get("/api/v1/projects"), owner, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(projectId))
                .andExpect(jsonPath("$[0].myRole").value("OWNER"));
        call(get("/api/v1/projects"), outsider, null)
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void onlyOwnerCanUpdateOrDeleteProject() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, member, "ADMIN");

        call(patch("/api/v1/projects/" + projectId), member, Map.of("name", "Renamed"))
                .andExpect(status().isForbidden());
        call(patch("/api/v1/projects/" + projectId), owner, Map.of("name", "Renamed"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));
        call(delete("/api/v1/projects/" + projectId), member, null)
                .andExpect(status().isForbidden());
        call(delete("/api/v1/projects/" + projectId), owner, null)
                .andExpect(status().isNoContent());
        call(get("/api/v1/projects/" + projectId), owner, null)
                .andExpect(status().isNotFound());
    }

    // ---------- members ----------

    @Test
    void addingMembersEnforcesRules() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, member, "MEMBER");

        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", member.getEmail(), "role", "VIEWER"))
                .andExpect(status().isConflict());
        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", viewer.getEmail(), "role", "OWNER"))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/projects/" + projectId + "/members"), member,
                Map.of("email", viewer.getEmail(), "role", "VIEWER"))
                .andExpect(status().isForbidden());
        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", "nobody@example.com", "role", "VIEWER"))
                .andExpect(status().isNotFound());
        call(get("/api/v1/projects/" + projectId + "/members"), member, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
    }

    // ---------- cross-project access prevention ----------

    @Test
    void outsiderCannotSeeOrChangeAnythingInAProject() throws Exception {
        long projectId = createProject(owner, "Secret");
        long taskId = createTask(owner, projectId, Map.of("title", "Hidden task"));

        call(get("/api/v1/projects/" + projectId), outsider, null).andExpect(status().isNotFound());
        call(get("/api/v1/projects/" + projectId + "/tasks"), outsider, null).andExpect(status().isNotFound());
        call(post("/api/v1/projects/" + projectId + "/tasks"), outsider, Map.of("title", "Sneaky"))
                .andExpect(status().isNotFound());
        call(get("/api/v1/tasks/" + taskId), outsider, null).andExpect(status().isNotFound());
        call(patch("/api/v1/tasks/" + taskId), outsider, Map.of("version", 0, "title", "Hacked"))
                .andExpect(status().isNotFound());
        call(delete("/api/v1/tasks/" + taskId), outsider, null).andExpect(status().isNotFound());
    }

    // ---------- tasks ----------

    @Test
    void viewerCanReadButNotWriteTasks() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, viewer, "VIEWER");
        addMember(projectId, member, "MEMBER");
        long taskId = createTask(member, projectId, Map.of("title", "Do it"));

        call(get("/api/v1/tasks/" + taskId), viewer, null).andExpect(status().isOk());
        call(post("/api/v1/projects/" + projectId + "/tasks"), viewer, Map.of("title", "Nope"))
                .andExpect(status().isForbidden());
        call(patch("/api/v1/tasks/" + taskId), viewer, Map.of("version", 0, "title", "Nope"))
                .andExpect(status().isForbidden());
        call(delete("/api/v1/tasks/" + taskId), viewer, null).andExpect(status().isForbidden());
    }

    @Test
    void taskCanOnlyBeAssignedToNonViewerMembers() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, member, "MEMBER");
        addMember(projectId, viewer, "VIEWER");

        call(post("/api/v1/projects/" + projectId + "/tasks"), owner,
                Map.of("title", "T", "assigneeId", member.getId()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.assignee.id").value(member.getId()))
                .andExpect(jsonPath("$.status").value("TODO"));
        call(post("/api/v1/projects/" + projectId + "/tasks"), owner,
                Map.of("title", "T", "assigneeId", viewer.getId()))
                .andExpect(status().isBadRequest());
        call(post("/api/v1/projects/" + projectId + "/tasks"), owner,
                Map.of("title", "T", "assigneeId", outsider.getId()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listFiltersPagesAndSorts() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, member, "MEMBER");
        createTask(owner, projectId, Map.of("title", "Alpha task", "priority", "HIGH", "dueDate", "2026-11-01"));
        createTask(owner, projectId, Map.of("title", "Bravo task", "priority", "LOW"));
        createTask(owner, projectId, Map.of("title", "Charlie task", "priority", "HIGH",
                "dueDate", "2026-12-01", "assigneeId", member.getId()));
        String url = "/api/v1/projects/" + projectId + "/tasks";

        call(get(url + "?priority=HIGH"), owner, null).andExpect(jsonPath("$.totalElements").value(2));
        call(get(url + "?assigneeId=" + member.getId()), owner, null).andExpect(jsonPath("$.totalElements").value(1));
        call(get(url + "?dueFrom=2026-11-15"), owner, null).andExpect(jsonPath("$.totalElements").value(1));
        call(get(url + "?dueTo=2026-11-30"), owner, null).andExpect(jsonPath("$.totalElements").value(1));
        call(get(url + "?status=COMPLETED"), owner, null).andExpect(jsonPath("$.totalElements").value(0));
        call(get(url + "?size=2&page=0&sort=title,asc"), owner, null)
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Alpha task"));
    }

    @Test
    void invalidFilterAndSortValuesReturnBadRequest() throws Exception {
        long projectId = createProject(owner, "Alpha");
        String url = "/api/v1/projects/" + projectId + "/tasks";

        call(get(url + "?status=NOT_A_STATUS"), owner, null).andExpect(status().isBadRequest());
        call(get(url + "?sort=password,asc"), owner, null).andExpect(status().isBadRequest());
        call(get(url + "?size=1000"), owner, null).andExpect(status().isBadRequest());
        call(get(url + "?dueFrom=2026-12-01&dueTo=2026-01-01"), owner, null).andExpect(status().isBadRequest());
    }

    @Test
    void staleVersionOnUpdateReturnsConflict() throws Exception {
        long projectId = createProject(owner, "Alpha");
        long taskId = createTask(owner, projectId, Map.of("title", "Original"));

        call(patch("/api/v1/tasks/" + taskId), owner, Map.of("version", 0, "status", "IN_PROGRESS"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.version").value(1));
        call(patch("/api/v1/tasks/" + taskId), owner, Map.of("version", 0, "status", "COMPLETED"))
                .andExpect(status().isConflict());
        call(patch("/api/v1/tasks/" + taskId), owner, Map.of("version", 1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void memberCanOnlyDeleteTheirOwnTasks() throws Exception {
        long projectId = createProject(owner, "Alpha");
        addMember(projectId, member, "MEMBER");
        long ownersTask = createTask(owner, projectId, Map.of("title", "Owner's"));
        long membersTask = createTask(member, projectId, Map.of("title", "Member's"));

        call(delete("/api/v1/tasks/" + ownersTask), member, null).andExpect(status().isForbidden());
        call(delete("/api/v1/tasks/" + membersTask), member, null).andExpect(status().isNoContent());
        call(delete("/api/v1/tasks/" + ownersTask), owner, null).andExpect(status().isNoContent());
        call(get("/api/v1/tasks/" + ownersTask), owner, null).andExpect(status().isNotFound());
    }

    // ---------- helpers ----------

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

    private long createProject(User actor, String name) throws Exception {
        return idOf(call(post("/api/v1/projects"), actor, Map.of("name", name)).andExpect(status().isCreated()));
    }

    private void addMember(long projectId, User who, String role) throws Exception {
        call(post("/api/v1/projects/" + projectId + "/members"), owner,
                Map.of("email", who.getEmail(), "role", role)).andExpect(status().isCreated());
    }

    private long createTask(User actor, long projectId, Map<String, Object> body) throws Exception {
        return idOf(call(post("/api/v1/projects/" + projectId + "/tasks"), actor, body)
                .andExpect(status().isCreated()));
    }

    private long idOf(ResultActions result) throws Exception {
        String json = result.andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("id").asLong();
    }
}
