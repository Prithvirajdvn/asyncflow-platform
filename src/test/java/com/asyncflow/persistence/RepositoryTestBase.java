package com.asyncflow.persistence;

import com.asyncflow.project.entity.Project;
import com.asyncflow.task.entity.Task;
import com.asyncflow.testsupport.PostgresTestContainer;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Runs against a shared Testcontainers PostgreSQL 16 instance (not H2), so Flyway migrations,
 * constraints and cascades are exercised exactly as in production. Each test rolls back its changes.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
abstract class RepositoryTestBase {

    @DynamicPropertySource
    static void configurePostgres(DynamicPropertyRegistry registry) {
        PostgresTestContainer.registerProperties(registry);
    }

    @Autowired
    protected TestEntityManager em;

    protected User persistUser(String name) {
        return em.persistAndFlush(new User(name + "@example.com", name, "$2a$10$testhashtesthashtesthash", Role.USER));
    }

    protected Project persistProject(User owner) {
        return em.persistAndFlush(new Project("Project of " + owner.getUsername(), "description", owner));
    }

    protected Task persistTask(Project project, User creator, String title) {
        return em.persistAndFlush(new Task(project, title, creator));
    }
}
