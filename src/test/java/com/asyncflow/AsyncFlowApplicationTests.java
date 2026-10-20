package com.asyncflow;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class AsyncFlowApplicationTests {

    @Test
    void contextLoads() {
        // Verifies the application starts against the test PostgreSQL database and Flyway runs.
    }
}
