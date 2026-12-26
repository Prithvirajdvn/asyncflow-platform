package com.asyncflow.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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

/** Malformed and unusual requests must produce clean, consistent 4xx errors, never a 500. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class ErrorHandlingApiTest {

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

    private User user;

    @BeforeEach
    void createUser() {
        String name = "errors" + UUID.randomUUID().toString().substring(0, 8);
        user = userRepository.save(new User(name + "@example.com", name, "$2a$10$hash", Role.USER));
    }

    @Test
    void aWrongHttpMethodReturns405() throws Exception {
        call(delete("/api/v1/auth/me"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    @Test
    void aBodyThatIsNotJsonReturns415() throws Exception {
        call(post("/api/v1/projects").contentType(MediaType.TEXT_PLAIN).content("name=Alpha"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
    }

    @Test
    void aMissingBodyReturns400() throws Exception {
        call(post("/api/v1/projects").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed JSON or invalid value in request body"));
    }

    @Test
    void aNonNumericIdInThePathReturns400() throws Exception {
        call(get("/api/v1/projects/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value 'abc' for parameter 'projectId'"));
    }

    @Test
    void anUnknownEnumValueOrBadDateInTheBodyReturns400() throws Exception {
        long projectId = createProject();
        String url = "/api/v1/projects/" + projectId + "/tasks";

        call(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"T\",\"priority\":\"URGENT\"}"))
                .andExpect(status().isBadRequest());
        call(post(url).contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"T\",\"dueDate\":\"31-12-2026\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidPaginationParametersReturn400() throws Exception {
        long projectId = createProject();
        String url = "/api/v1/projects/" + projectId + "/tasks";

        call(get(url + "?page=-1")).andExpect(status().isBadRequest());
        call(get(url + "?size=0")).andExpect(status().isBadRequest());
        call(get(url + "?page=abc")).andExpect(status().isBadRequest());
    }

    @Test
    void everyErrorHasTheSameFields() throws Exception {
        call(get("/api/v1/projects/999999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.path").value("/api/v1/projects/999999999"));
    }

    // ---- helpers ----

    private ResultActions call(MockHttpServletRequestBuilder request) throws Exception {
        request.header("Authorization", "Bearer " + tokenService.issue(user).value());
        return mvc.perform(request);
    }

    private long createProject() throws Exception {
        String json = call(post("/api/v1/projects").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("name", "Alpha"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("id").asLong();
    }
}
