# AsyncFlow: Project File Guide (as of Milestone 5)

This guide explains every file in the project: what it is for, and what each column, field and method means. Keep it in the `docs` folder of the project. As new milestones add files, add them here.

## Contents

1. Project layout
2. Root files and documentation files (`pom.xml`, `.env.example`, `.gitignore`, `README.md`, `docs/*`)
3. Configuration files
4. Database migration (`V1__create_core_schema.sql`)
5. Java code: main application
6. Java code: tests
7. Annotation and concept glossary

---

## 1. Project layout

```
asyncflow/
├── pom.xml                         Maven build file (dependencies, Java version)
├── .env.example                    Template for local secrets (copy to .env)
├── .gitignore                      Files Git must not track
├── README.md                       Setup and run instructions
├── docs/
│   ├── PROJECT_FILES.md            This guide
│   ├── API.md                      REST API contract, authentication, permissions, error format
│   └── postman/AsyncFlow-M5.postman_collection.json   Importable Postman collection
└── src/
    ├── main/
    │   ├── java/com/asyncflow/
    │   │   ├── AsyncFlowApplication.java
    │   │   ├── config/SchedulingConfig.java
    │   │   ├── common/
    │   │   │   ├── entity/Auditable.java
    │   │   │   ├── exception/{ApiException, ApiError, GlobalExceptionHandler}
    │   │   │   ├── text/Texts.java
    │   │   │   └── web/{PageRequests, PageResponse}
    │   │   ├── security/{CurrentUserProvider, JwtCurrentUserProvider, SecurityConfig, JwtConfig,
    │   │   │             JwtProperties, RevokedTokenValidator, JsonAuthenticationEntryPoint,
    │   │   │             JsonAccessDeniedHandler}
    │   │   ├── auth/        entity/RevokedToken   repository/RevokedTokenRepository
    │   │   │                dto/{RegisterRequest, LoginRequest, AuthResponse}
    │   │   │                service/{AuthService, TokenService, RevokedTokenCleanup}
    │   │   │                controller/AuthController
    │   │   ├── user/        entity/{Role, User}   repository/UserRepository   dto/{UserSummary, UserResponse}
    │   │   │                service/UserService    controller/AdminUserController
    │   │   ├── project/     entity/{ProjectRole, Project, ProjectMember}
    │   │   │                repository/{ProjectRepository, ProjectMemberRepository}
    │   │   │                dto/{CreateProjectRequest, UpdateProjectRequest, ProjectResponse,
    │   │   │                     AddMemberRequest, UpdateMemberRoleRequest, MemberResponse}
    │   │   │                service/{ProjectAccessService, ProjectService, ProjectMemberService}
    │   │   │                controller/{ProjectController, ProjectMemberController}
    │   │   ├── task/        entity/{TaskStatus, TaskPriority, Task}
    │   │   │                repository/{TaskRepository, TaskSpecifications}
    │   │   │                dto/{CreateTaskRequest, UpdateTaskRequest, TaskFilter, TaskResponse}
    │   │   │                service/{TaskService, TaskAccessService}   controller/TaskController
    │   │   ├── comment/     entity/TaskComment   repository/TaskCommentRepository
    │   │   │                dto/{CreateCommentRequest, CommentResponse}
    │   │   │                service/CommentService   controller/CommentController
    │   │   ├── activity/    entity/{ActivityAction, TaskActivity}   repository/TaskActivityRepository
    │   │   │                dto/ActivityResponse   service/ActivityService   controller/ActivityController
    │   │   └── notification/ entity/{NotificationType, Notification}   repository/NotificationRepository
    │   │                    dto/{NotificationResponse, UnreadCountResponse}
    │   │                    service/NotificationService   controller/NotificationController
    │   └── resources/
    │       ├── application.yml
    │       ├── application-local.yml
    │       └── db/migration/{V1__create_core_schema.sql, V2__create_revoked_tokens.sql}
    └── test/
        ├── java/com/asyncflow/
        │   ├── AsyncFlowApplicationTests.java
        │   ├── persistence/ {RepositoryTestBase, UserRepositoryTest, ProjectRepositoryTest,
        │   │                 TaskRepositoryTest, NotificationRepositoryTest, CollaborationRepositoryTest}
        │   ├── project/service/ProjectMemberServiceTest
        │   ├── task/service/TaskServiceTest
        │   ├── comment/service/CommentServiceTest
        │   ├── notification/service/NotificationServiceTest
        │   ├── auth/ {AuthServiceTest, AuthApiTest}
        │   └── api/ {ProjectTaskApiTest, CollaborationApiTest}
        └── resources/application-test.yml
```

Package rule: code is grouped by feature (user, project, task, ...). Inside each feature, `entity` holds database-mapped classes and `repository` holds database access interfaces. Milestone 3 added `dto`, `service` and `controller` packages to the user, project and task features; later milestones add them to the other features.

---

## 2. Root files

### `pom.xml`

The Maven build file. It tells Maven which Java version to use, which libraries to download and how to build the app.

| Element | Meaning |
|---|---|
| `parent: spring-boot-starter-parent 3.3.5` | Supplies compatible versions of all Spring libraries, so individual dependencies need no version number |
| `java.version = 17` | Compile and run with Java 17 |
| `spring-boot-starter-web` | REST support: embedded Tomcat server, Spring MVC, JSON (Jackson) |
| `spring-boot-starter-data-jpa` | Hibernate and Spring Data JPA for database access |
| `spring-boot-starter-validation` | Bean Validation annotations (`@NotBlank`, `@Size`, ...), used from Milestone 3 |
| `spring-boot-starter-actuator` | Operational endpoints, here `/actuator/health` |
| `postgresql` (runtime) | JDBC driver that lets Java talk to PostgreSQL; only needed at runtime |
| `flyway-core` | The database migration engine |
| `flyway-database-postgresql` | PostgreSQL support for Flyway 10+; without it Flyway reports "Unsupported Database" |
| `spring-boot-starter-test` (test scope) | JUnit 5, Mockito, AssertJ, Awaitility, MockMvc and Spring's test support |
| `spring-boot-starter-security` | Spring Security: the filter chain that protects every request (Milestone 4) |
| `spring-boot-starter-oauth2-resource-server` | Reads and validates `Authorization: Bearer` JWTs and brings the Nimbus library used to sign them. It does not need an external identity provider (Milestone 4) |
| `spring-security-test` (test scope) | Test support for security (Milestone 4) |
| `spring-boot-maven-plugin` | Packages the app as a runnable jar and provides `mvn spring-boot:run` |

Spring Security was added in Milestone 4; it stays compatible with a later Keycloak or Entra ID (OIDC) setup because tokens are validated through the standard resource-server support.

### `.env.example`

A template for the git-ignored `.env` file. Copy it to `.env` and set real values. Spring loads `.env` in the `local` profile.

| Variable | Meaning |
|---|---|
| `DB_URL` | JDBC address of the main database, e.g. `jdbc:postgresql://localhost:5432/asyncflow` |
| `DB_USERNAME` | Database user the app logs in as (`asyncflow`) |
| `DB_PASSWORD` | That user's password |
| `TEST_DB_URL` | JDBC address of the separate test database (`asyncflow_test`) |
| `TEST_DB_USERNAME` | User for the test database |
| `TEST_DB_PASSWORD` | Password for the test database user |
| `SERVER_PORT` | HTTP port the app listens on (defaults to 8080 if not set) |
| `JWT_SECRET` | Secret used to sign and verify tokens. Required, at least 32 characters; the app will not start without it. Keep it private. The file includes a PowerShell command that generates one |
| `JWT_ACCESS_TOKEN_TTL` | How long a login token stays valid, for example `15m` or `60m`. The built-in default is `15m`; the template sets `60m` for convenient local testing |

### `.gitignore`

Lists what Git must never commit: `target/` (build output), `.env` (your passwords), IDE folders and files (`.idea/`, `*.iml`, `.vscode/`, `.classpath`, `.project`, `.settings/`) and `*.log`.

### `README.md`

Setup instructions: prerequisites, database creation SQL, `.env` setup, how to run and test, and troubleshooting.

### `docs/` files

| File | Purpose |
|---|---|
| `docs/PROJECT_FILES.md` | This guide |
| `docs/API.md` | The REST API contract: every endpoint with body and status codes, how authentication and logout work (and their limitations), the project role permission table, list filters, the optimistic-locking rule, comments, the activity history (what is recorded and when), notifications (who gets one) and the error format |
| `docs/postman/AsyncFlow-M5.postman_collection.json` | Postman collection with folders 0 Setup, 1 Auth, 2 Projects, 3 Members, 4 Tasks, 5 Comments, 6 Activity, 7 Notifications and 8 Cleanup. Collection variables: `baseUrl`, `password`, `actingAs` (alice, bob or carol: who the requests act as), `token_alice/bob/carol`, `userId_alice/bob/carol`, `projectId`, `taskId`, `taskVersion`, `commentId`, `notificationId`. A collection-level script adds `Authorization: Bearer <token of actingAs>` to every request except register, login and health. Login requests save the token and user id; create requests save the new ids; the task update saves the new version. Folder 7 starts with a request that switches `actingAs` to bob (bob is the assignee, so he has notifications) and ends with one that switches back to alice. Folder 8 holds the destructive requests (delete task, change role, remove member, delete project, logout) so the other folders can run in order without breaking each other |

---

## 3. Configuration files

### `src/main/resources/application.yml`

Shared configuration used in every environment. Environment-specific values come from environment variables so the same build runs locally, in Docker and in the cloud.

| Key | Value | Meaning |
|---|---|---|
| `spring.application.name` | `asyncflow` | Application name shown in logs |
| `spring.profiles.default` | `local` | Profile used when `SPRING_PROFILES_ACTIVE` is not set, so plain `mvn spring-boot:run` uses `local` |
| `spring.datasource.url / username / password` | `${DB_URL}` etc. | Database connection, read from environment variables or `.env` |
| `spring.jpa.open-in-view` | `false` | Database sessions close at the end of the service layer, which stops accidental lazy loading in controllers |
| `spring.jpa.hibernate.ddl-auto` | `validate` | Hibernate only checks that entities match the tables; it never creates or changes tables |
| `spring.jpa.properties.hibernate.jdbc.time_zone` | `UTC` | Timestamps are stored and read in UTC |
| `spring.flyway.enabled` | `true` | Run migrations at startup |
| `spring.flyway.locations` | `classpath:db/migration` | Folder containing the migration scripts |
| `server.port` | `${SERVER_PORT:8080}` | HTTP port, 8080 unless overridden |
| `management.endpoints.web.exposure.include` | `health,info` | Only these actuator endpoints are reachable over HTTP |
| `management.endpoint.health.show-details` | `never` | Health shows only `UP` or `DOWN`, with no internal details |
| `app.jwt.secret` | `${JWT_SECRET}` | Token signing secret; startup fails if missing or shorter than 32 characters |
| `app.jwt.issuer` | `asyncflow` | Written into every token (`iss`) and checked when tokens are validated |
| `app.jwt.access-token-ttl` | `${JWT_ACCESS_TOKEN_TTL:15m}` | Token lifetime |

### `src/main/resources/application-local.yml`

Applies only in the `local` profile.

- `spring.config.import: optional:file:.env[.properties]` loads `KEY=VALUE` pairs from `.env` in the working directory. `optional` means no error if the file is missing (a missing file then shows up as an unresolved placeholder).
- `logging.level.com.asyncflow: DEBUG` prints detailed logs for the app's own packages.

### `src/test/resources/application-test.yml`

Applies when a test uses `@ActiveProfiles("test")`. It also imports `.env`, and points the datasource at `TEST_DB_URL`, `TEST_DB_USERNAME` and `TEST_DB_PASSWORD`, so tests use `asyncflow_test` and never touch your development data. It also sets a fixed, test-only `app.jwt.secret`, so tests need no real secret.

---

## 4. Database migration

### `src/main/resources/db/migration/V1__create_core_schema.sql`

Flyway runs this once and records it in `flyway_schema_history`. The name format is `V<version>__<description>.sql` (two underscores). Never edit it after it has been applied; add `V2__...sql` for changes.

Conventions: primary keys are `BIGSERIAL` (auto-incrementing 64-bit integers). Timestamps are `TIMESTAMPTZ` (with time zone). Enum-like columns are `VARCHAR` with a `CHECK` constraint so the database rejects invalid values.

#### Table `users`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | User ID |
| `email` | VARCHAR(255) | Login email; unique ignoring case (index `uq_users_email_lower` on `lower(email)`) |
| `username` | VARCHAR(50) | Display name; unique (`uq_users_username`) |
| `password_hash` | VARCHAR(100) | BCrypt hash of the password (never the password itself) |
| `role` | VARCHAR(20) | `USER` or `ADMIN` (check constraint) |
| `created_at` / `updated_at` | TIMESTAMPTZ | Row creation and last update time (default `now()`) |

#### Table `projects`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Project ID |
| `name` | VARCHAR(150) | Project name |
| `description` | TEXT, nullable | Free-text description |
| `owner_id` | BIGINT, FK → users | The user who owns the project (user cannot be deleted while they own one) |
| `created_at` / `updated_at` | TIMESTAMPTZ | Timestamps |

Index: `idx_projects_owner` on `owner_id`.

#### Table `project_members`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Membership ID |
| `project_id` | BIGINT, FK → projects | Deleted automatically when the project is deleted (`ON DELETE CASCADE`) |
| `user_id` | BIGINT, FK → users | Deleted automatically when the user is deleted (`ON DELETE CASCADE`) |
| `role` | VARCHAR(20) | `OWNER`, `ADMIN`, `MEMBER` or `VIEWER` (check constraint) |
| `joined_at` | TIMESTAMPTZ | When the user was added |

Constraints: `uq_project_members` means a user can be a member of a project only once. Index: `idx_project_members_user` on `user_id`.

#### Table `tasks`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Task ID |
| `project_id` | BIGINT, FK → projects | Cascade delete with the project |
| `title` | VARCHAR(200) | Task title |
| `description` | TEXT, nullable | Details |
| `status` | VARCHAR(20), default `TODO` | `TODO`, `IN_PROGRESS`, `BLOCKED`, `COMPLETED` |
| `priority` | VARCHAR(20), default `MEDIUM` | `LOW`, `MEDIUM`, `HIGH`, `CRITICAL` |
| `creator_id` | BIGINT, FK → users | Who created the task |
| `assignee_id` | BIGINT, FK → users, nullable | Who is assigned; set to null if that user is deleted (`ON DELETE SET NULL`) |
| `due_date` | DATE, nullable | Due date (no time part) |
| `version` | BIGINT, default 0 | Optimistic-locking counter, incremented on every update |
| `created_at` / `updated_at` | TIMESTAMPTZ | Timestamps |

Indexes (for the filters planned in Milestone 3): `idx_tasks_project_status`, `idx_tasks_project_priority`, `idx_tasks_project_due` and `idx_tasks_assignee`.

#### Table `task_comments`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Comment ID |
| `task_id` | BIGINT, FK → tasks | Cascade delete with the task |
| `author_id` | BIGINT, FK → users | Who wrote it |
| `body` | TEXT | Comment text |
| `created_at` | TIMESTAMPTZ | When it was written |

Index: `idx_task_comments_task` on `(task_id, created_at)`.

#### Table `task_activity`

An append-only audit log.

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Record ID |
| `project_id` | BIGINT, FK → projects | Cascade delete with the project |
| `task_id` | BIGINT, FK → tasks, nullable | Task involved; cascade delete with the task |
| `actor_id` | BIGINT, FK → users | Who performed the action |
| `action` | VARCHAR(40) | `TASK_CREATED`, `TASK_ASSIGNED`, `STATUS_CHANGED`, `PRIORITY_CHANGED`, `COMMENT_ADDED` |
| `details` | VARCHAR(500), nullable | Short text such as "TODO -> IN_PROGRESS" |
| `created_at` | TIMESTAMPTZ | When it happened |

Indexes: `idx_task_activity_task` and `idx_task_activity_project`, each on the ID plus `created_at`.

#### Table `notifications`

| Column | Type | Meaning |
|---|---|---|
| `id` | BIGSERIAL, PK | Notification ID |
| `recipient_id` | BIGINT, FK → users | Who receives it; cascade delete with the user |
| `task_id` | BIGINT, FK → tasks, nullable | Related task; set to null if the task is deleted, so the notification survives |
| `type` | VARCHAR(40) | `TASK_ASSIGNED`, `TASK_STATUS_CHANGED`, `COMMENT_ADDED` |
| `message` | VARCHAR(500) | Text shown to the user |
| `read_at` | TIMESTAMPTZ, nullable | Null means unread; a timestamp means read |
| `created_at` | TIMESTAMPTZ | When it was created |

Indexes: `idx_notifications_recipient` on `(recipient_id, created_at DESC)` and a partial index `idx_notifications_unread` covering only rows where `read_at IS NULL`, which makes the unread count fast.

### `src/main/resources/db/migration/V2__create_revoked_tokens.sql`

Added in Milestone 4; Flyway applies it automatically on the next start (V1 is untouched).

#### Table `revoked_tokens`

| Column | Type | Meaning |
|---|---|---|
| `jti` | VARCHAR(64), PK | The unique id of a logged-out token (the JWT `jti` claim, a UUID) |
| `expires_at` | TIMESTAMPTZ | When the token would have expired anyway; after that the row is no longer needed |
| `revoked_at` | TIMESTAMPTZ, default `now()` | When the user logged out |

Index: `idx_revoked_tokens_expires` on `expires_at`, used by the cleanup job.

---

## 5. Java code: main application

### `AsyncFlowApplication.java`

The entry point. `@SpringBootApplication` turns on component scanning, auto-configuration and configuration support. `main(String[] args)` starts the Spring application and the embedded web server.

### `common/entity/Auditable.java`

A base class (`@MappedSuperclass`, so it has no table of its own) that gives its subclasses created and updated timestamps.

| Member | Meaning |
|---|---|
| `createdAt` (`created_at`) | Set once when the row is first saved; `updatable = false` stops later changes |
| `updatedAt` (`updated_at`) | Refreshed on every update |
| `onCreate()` | `@PrePersist` callback: sets both timestamps to the current instant before the first insert |
| `onUpdate()` | `@PreUpdate` callback: sets `updatedAt` before each update |
| `getCreatedAt()`, `getUpdatedAt()` | Read-only getters |

`User`, `Project` and `Task` extend it. Append-only tables (comments, activity, notifications, memberships) manage their own single timestamp.

### User feature

**`user/entity/Role.java`**: enum with `USER` and `ADMIN`, the application-wide roles.

**`user/entity/User.java`**: maps to table `users`; extends `Auditable`.

| Field | Column | Meaning |
|---|---|---|
| `id` | `id` | Generated by the database (`GenerationType.IDENTITY`) |
| `email` | `email` | Login email |
| `username` | `username` | Display name |
| `passwordHash` | `password_hash` | BCrypt hash |
| `role` | `role` | Stored as text via `@Enumerated(EnumType.STRING)` |

Constructors: a `protected` no-argument one (required by JPA, hidden from application code) and a public `User(email, username, passwordHash, role)`. Only getters exist; there are no setters, so identity data can't be changed by accident.

**`user/repository/UserRepository.java`**: extends `JpaRepository<User, Long>`, which already gives `save`, `findById`, `delete`, `findAll` and more.

| Method | Meaning |
|---|---|
| `findByEmail(String)` | Looks up a user by exact email. Callers must lower-case first |
| `existsByEmailIgnoreCase(String)` | True if any user has that email, ignoring case (for registration checks) |
| `existsByUsername(String)` | True if the username is taken |

Spring Data builds the SQL from the method names; no query is written by hand.

### Project feature

**`project/entity/ProjectRole.java`**: enum `OWNER`, `ADMIN`, `MEMBER`, `VIEWER`, the role of a user inside one project.

**`project/entity/Project.java`**: table `projects`; extends `Auditable`.

| Field | Meaning |
|---|---|
| `id` | Generated ID |
| `name` | Project name (max 150) |
| `description` | Optional text (`columnDefinition = "text"`) |
| `owner` | Lazy `@ManyToOne` to `User`, column `owner_id`, required |

Methods: constructor `Project(name, description, owner)`, getters, and setters `setName` and `setDescription` (the only fields allowed to change later).

**`project/entity/ProjectMember.java`**: table `project_members`; links a user to a project with a role.

| Field | Meaning |
|---|---|
| `project`, `user` | Lazy `@ManyToOne` references (`project_id`, `user_id`) |
| `role` | `ProjectRole`, stored as text |
| `joinedAt` | Set by `onCreate()` (`@PrePersist`) when saved |

Methods: constructor `ProjectMember(project, user, role)`, getters, `setRole(ProjectRole)` for role changes.

**`project/repository/ProjectRepository.java`**: plain `JpaRepository<Project, Long>`, with no extra methods yet.

**`project/repository/ProjectMemberRepository.java`**:

| Method | Meaning |
|---|---|
| `findByProjectIdAndUserId(projectId, userId)` | Returns the membership (and so the role) of a user in a project; the basis of access control |
| `existsByProjectIdAndUserId(projectId, userId)` | True if the user belongs to the project |
| `findAllWithProjectByUserId(userId)` | JPQL query with `join fetch pm.project`: loads the memberships and their projects in a single SQL statement, which avoids the N+1 query problem when listing "my projects". Ordered newest project first |
| `findAllWithUserByProjectId(projectId)` | JPQL query with `join fetch pm.user`: loads a project's memberships and their users in one statement, ordered by `joinedAt` (added in Milestone 3) |

### Task feature

**`task/entity/TaskStatus.java`**: `TODO`, `IN_PROGRESS`, `BLOCKED`, `COMPLETED`.

**`task/entity/TaskPriority.java`**: `LOW`, `MEDIUM`, `HIGH`, `CRITICAL`.

**`task/entity/Task.java`**: table `tasks`; extends `Auditable`.

| Field | Meaning |
|---|---|
| `id` | Generated ID |
| `project` | Lazy `@ManyToOne`, `project_id`, required |
| `title`, `description` | Text fields |
| `status` | Defaults to `TODO` in Java |
| `priority` | Defaults to `MEDIUM` in Java |
| `creator` | Lazy `@ManyToOne`, `creator_id`, required |
| `assignee` | Lazy `@ManyToOne`, `assignee_id`, optional |
| `dueDate` | `LocalDate` (`due_date`), optional |
| `version` | `@Version`: Hibernate adds `AND version = ?` to every update and bumps it. If another transaction changed the row first, zero rows match and an optimistic-locking exception is thrown |

Methods: constructor `Task(project, title, creator)`, getters for all fields, setters for `title`, `description`, `status`, `priority`, `assignee`, `dueDate`. `project`, `creator` and `version` have no setters.

**`task/repository/TaskRepository.java`**: extends `JpaRepository<Task, Long>` and `JpaSpecificationExecutor<Task>` (which adds `findAll(Specification, Pageable)` for dynamic filters).

| Method | Meaning |
|---|---|
| `findByProjectId(projectId, Pageable)` | One page of a project's tasks (from Milestone 2; the API now uses the specification search instead) |
| `findAll(Specification<Task>, Pageable)` | Overridden to add `@EntityGraph(attributePaths = {"creator", "assignee"})`, so each page of tasks loads its creator and assignee in the same query instead of one extra query per task |
| `findWithDetailsById(id)` | Loads one task with creator and assignee (entity graph). "WithDetails" is only a readable label; Spring Data ignores it and queries by `id` |
| `unassignInProject(projectId, userId, ts)` | Bulk `update` JPQL: sets `assignee = null` and `updatedAt = ts` for a project's tasks assigned to that user. Returns the number of rows changed. `@Modifying(flushAutomatically = true, clearAutomatically = true)` writes pending changes first and then clears the persistence context so no stale entities remain. Used when a member leaves a project. It does not bump `version` |

### Comment feature

**`comment/entity/TaskComment.java`**: table `task_comments`. Fields: `id`, `task` (lazy, `task_id`), `author` (lazy, `author_id`), `body` (text), `createdAt` (set by `@PrePersist onCreate()`). Constructor `TaskComment(task, author, body)` plus getters. Comments cannot be edited.

**`comment/repository/TaskCommentRepository.java`**:

| Method | Meaning |
|---|---|
| `findByTaskIdOrderByCreatedAtAsc(taskId)` | A task's comments oldest first, as a plain list (Milestone 2) |
| `findByTaskId(taskId, Pageable)` | One page of a task's comments. `@EntityGraph(attributePaths = "author")` loads each author in the same query instead of one extra query per comment (Milestone 5) |

### Activity feature

**`activity/entity/ActivityAction.java`**: `TASK_CREATED`, `TASK_ASSIGNED`, `STATUS_CHANGED`, `PRIORITY_CHANGED`, `COMMENT_ADDED`.

**`activity/entity/TaskActivity.java`**: table `task_activity`, an append-only audit entry. Fields: `id`, `project` (required), `task` (optional), `actor` (the user who did it), `action`, `details` (short text, max 500) and `createdAt`. Constructor `TaskActivity(project, task, actor, action, details)` and getters only.

**`activity/repository/TaskActivityRepository.java`**: `findByTaskId(taskId, Pageable)` returns a page of a task's history. Since Milestone 5 it has `@EntityGraph(attributePaths = "actor")`, so each actor is loaded in the same query (no N+1).

### Notification feature

**`notification/entity/NotificationType.java`**: `TASK_ASSIGNED`, `TASK_STATUS_CHANGED`, `COMMENT_ADDED`.

**`notification/entity/Notification.java`**: table `notifications`.

| Member | Meaning |
|---|---|
| `recipient` | The user who receives it (lazy, required) |
| `task` | Related task, optional (set to null in the database if the task is deleted) |
| `type`, `message` | Kind and display text |
| `readAt` | Null while unread |
| `createdAt` | Set by `@PrePersist` |
| `isRead()` | True when `readAt` is not null |
| `markRead(Instant when)` | Sets `readAt` only if it is still null, so marking it read twice keeps the first time |

**`notification/repository/NotificationRepository.java`**:

| Method | Meaning |
|---|---|
| `findByRecipientId(recipientId, Pageable)` | One page of a user's notifications |
| `findByRecipientIdAndReadAtIsNull(recipientId, Pageable)` | One page of only the unread ones (Milestone 5) |
| `countByRecipientIdAndReadAtIsNull(recipientId)` | Number of unread notifications for a user |

### Cross-cutting code (Milestone 3)

**`common/exception/ApiException.java`**: a `RuntimeException` carrying an `HttpStatus` (field `status`, getter `getStatus()`). Services throw it for business rules. Static factories: `badRequest`, `unauthorized`, `forbidden`, `notFound`, `conflict`, each taking a message.

**`common/exception/ApiError.java`**: the JSON error body (a record). Fields: `timestamp`, `status`, `error` (the reason phrase), `message`, `path`, `fieldErrors` (list of `FieldViolation(field, message)`; omitted when empty). `ApiError.of(status, message, path, fieldErrors)` builds one.

**`common/exception/GlobalExceptionHandler.java`**: `@RestControllerAdvice` that converts exceptions into `ApiError` responses.

| Exception | Response |
|---|---|
| `ApiException` | Its own status and message |
| `MethodArgumentNotValidException` (failed `@Valid`) | 400 "Validation failed" with `fieldErrors` |
| `HttpMessageNotReadableException` (bad JSON, bad enum in body) | 400 "Malformed JSON or invalid value in request body" |
| `MethodArgumentTypeMismatchException` (bad enum, number or date in URL) | 400 "Invalid value 'x' for parameter 'y'" |
| `ObjectOptimisticLockingFailureException` (race detected by `@Version`) | 409 |
| `DataIntegrityViolationException` (a database constraint was hit) | 409 "The request conflicts with existing data"; the cause is logged, never returned |
| `AccessDeniedException` thrown inside a controller | 403 (safety net; normally the security filter chain answers first) |
| `AuthenticationException` thrown inside a controller | 401 (same) |
| Any Spring `ErrorResponse` with a 4xx status (unknown path 404, wrong method 405, ...) | Keeps its status |
| Anything else | 500 "An unexpected error occurred"; the stack trace is logged only |

**`common/web/PageRequests.java`**: `of(page, size, sort, allowedSortFields)` turns query parameters into a `Pageable`. Rejects `page < 0`, `size` outside 1 to 100 (`MAX_SIZE`), a sort field not in the whitelist and a direction other than `asc`/`desc` (all 400). Always adds `id` as a tie-breaker, in the same direction as the main sort, so paging is stable and "newest first" stays correct when rows share a timestamp.

**`common/web/PageResponse.java`**: record `(content, page, size, totalElements, totalPages)` with `from(Page)`. Used instead of returning Spring's `PageImpl`, so the JSON shape is stable.

**`security/CurrentUserProvider.java`**: interface with `Long currentUserId()`. Controllers depend on this, so how the caller is identified can change without touching them. Milestone 3 used a temporary header implementation; since Milestone 4 it is `JwtCurrentUserProvider`. See "Authentication and authorization (Milestone 4)" below for the whole security package.

### DTOs (Milestone 3)

DTOs are Java `record`s: immutable carriers of request and response data, so entities are never returned directly.

| Record | Fields and validation |
|---|---|
| `user/dto/UserSummary` | `id`, `username`. `from(User)` returns null for null |
| `project/dto/CreateProjectRequest` | `name` (not blank, max 150), `description` (max 5000) |
| `project/dto/UpdateProjectRequest` | `name` (max 150, must not be blank if present), `description` (max 5000). Null means "no change" |
| `project/dto/ProjectResponse` | `id`, `name`, `description`, `ownerId`, `myRole` (the caller's role), `createdAt`, `updatedAt`. `from(project, role)` |
| `project/dto/AddMemberRequest` | `email` (not blank, valid email, max 255), `role` (required) |
| `project/dto/UpdateMemberRoleRequest` | `role` (required) |
| `project/dto/MemberResponse` | `userId`, `username`, `email`, `role`, `joinedAt`. `from(ProjectMember)` |
| `task/dto/CreateTaskRequest` | `title` (not blank, max 200), `description` (max 5000), `priority` (optional, default MEDIUM), `assigneeId` (optional), `dueDate` (optional) |
| `task/dto/UpdateTaskRequest` | `version` (required), then optional `title`, `description`, `status`, `priority`, `assigneeId`, `dueDate`, plus `clearAssignee` and `clearDueDate` flags to remove those values. Null means "no change" |
| `task/dto/TaskFilter` | Optional `status`, `priority`, `assigneeId`, `dueFrom`, `dueTo` (inclusive). Built by the controller from query parameters |
| `task/dto/TaskResponse` | `id`, `projectId`, `title`, `description`, `status`, `priority`, `creator`, `assignee` (both `UserSummary`; assignee can be null), `dueDate`, `version`, `createdAt`, `updatedAt`. `from(Task)` must be called inside a transaction because creator and assignee are lazy |

### `task/repository/TaskSpecifications.java`

`forProject(projectId, filter)` builds a `Specification<Task>`, a dynamic WHERE clause. It always filters on the project, and adds an `and` condition only for each filter that is not null: status equals, priority equals, assignee id equals, due date greater than or equal to `dueFrom`, due date less than or equal to `dueTo`. Tasks with no due date never match a due-date filter.

### Services (Milestone 3)

Services hold the business rules. They take the acting user's id as a parameter and are `@Transactional`; they return DTOs, because lazy relations can only be read inside the transaction.

**`project/service/ProjectAccessService.java`**: the one place for permission checks.

| Method | Meaning |
|---|---|
| `requireMembership(projectId, userId)` | Returns the membership or throws 404 "Project not found". Non-members get 404 rather than 403 so the project's existence is not revealed |
| `requireMembership(projectId, userId, notFoundMessage)` | Same with a custom message (tasks use "Task not found") |
| `requireRole(projectId, userId, roles...)` | Membership plus a role check; throws 403 if the role is not listed |
| `checkRole(member, roles...)` | Role check on an already-loaded membership |

**`project/service/ProjectService.java`**

| Method | Meaning |
|---|---|
| `create(userId, request)` | Saves the project and adds the creator as OWNER member in one transaction |
| `listMine(userId)` | The caller's projects with their role in each |
| `get(userId, projectId)` | Any member may read |
| `update(userId, projectId, request)` | OWNER only; rejects an empty PATCH (400); uses `saveAndFlush` so `updatedAt` in the response is the new value |
| `delete(userId, projectId)` | OWNER only; deletes and flushes, and the database cascades to members, tasks, comments and activity |

**`project/service/ProjectMemberService.java`**: member rules. OWNER and ADMIN manage members; the OWNER role is never granted or changed; only the OWNER may grant, change or remove ADMIN.

| Method | Meaning |
|---|---|
| `list(userId, projectId)` | Any member may list members |
| `add(actorId, projectId, request)` | Looks the user up by lower-cased email. 404 unknown email, 409 already a member, 400 for OWNER, 403 when a non-owner grants ADMIN |
| `changeRole(actorId, projectId, targetUserId, request)` | Changes another member's role under the same rules |
| `remove(actorId, projectId, targetUserId)` | A member may remove themselves; OWNER/ADMIN may remove others; the owner can never be removed. Also unassigns the removed member's tasks in that project |

**`task/service/TaskService.java`**: everyone in a project can read tasks. OWNER, ADMIN and MEMBER can create and edit; VIEWER is read-only.

| Method | Meaning |
|---|---|
| `create(userId, projectId, request)` | Needs a writer role. Status starts as TODO. Assignee must be a non-viewer member. Records `TASK_CREATED` (and `TASK_ASSIGNED` plus a notification when assigned) |
| `list(userId, projectId, filter, pageable)` | Membership required; rejects `dueFrom` after `dueTo`; runs the specification search and maps to a `PageResponse` |
| `get(userId, taskId)` | Non-members get 404 "Task not found" |
| `update(userId, taskId, request)` | Needs a writer role. Order of checks: membership, role, then version (409 if it differs from the stored version), then argument rules (400 for conflicting or empty fields). Applies only non-null fields, then `saveAndFlush` so the response shows the new version. Afterwards `recordChanges` writes one history entry per real change (status, priority, assignee) and creates notifications for status changes and new assignees |
| `delete(userId, taskId)` | OWNER and ADMIN can delete any task; a MEMBER only tasks they created; VIEWER never |

### Controllers (Milestone 3)

Controllers only translate HTTP to service calls: `@Valid @RequestBody` validates the body, `currentUser.currentUserId()` identifies the caller. See `docs/API.md` for full request and response details.

| Class | Endpoints |
|---|---|
| `project/controller/ProjectController` (`/api/v1/projects`) | `POST` (201), `GET` (list), `GET /{projectId}`, `PATCH /{projectId}`, `DELETE /{projectId}` (204) |
| `project/controller/ProjectMemberController` (`/api/v1/projects/{projectId}/members`) | `GET`, `POST` (201), `PATCH /{userId}`, `DELETE /{userId}` (204) |
| `task/controller/TaskController` (`/api/v1`) | `POST /projects/{projectId}/tasks` (201), `GET /projects/{projectId}/tasks` (filters, `page`, `size`, `sort`; sort fields `createdAt`, `updatedAt`, `dueDate`, `title`), `GET /tasks/{taskId}`, `PATCH /tasks/{taskId}`, `DELETE /tasks/{taskId}` (204) |

### Authentication and authorization (Milestone 4)

How it works: `POST /auth/login` checks the BCrypt hash and returns a signed JWT. The client sends it as `Authorization: Bearer <token>`. For each request the security filter chain verifies the signature, issuer, expiry and the logout denylist, turns the token's `roles` claim into authorities, and stores the result in the security context. `JwtCurrentUserProvider` then reads the user id from the token's `sub` claim, so services never see the token.

**Token claims**

| Claim | Meaning |
|---|---|
| `sub` | The user id |
| `iss` | The issuer (`app.jwt.issuer`) |
| `iat` / `exp` | Issued-at and expiry times |
| `jti` | Unique token id, used for logout |
| `username` | Display name |
| `roles` | Global roles, for example `["USER"]`; mapped to `ROLE_USER` |

#### `security/` package

| File | Purpose |
|---|---|
| `JwtProperties` | Record bound to `app.jwt.*`: `secret` (not blank, at least 32 characters), `issuer`, `accessTokenTtl`. Validated at startup. Its `toString()` hides the secret |
| `JwtConfig` | Creates the `JwtEncoder` (signs with HMAC-SHA256 using the secret) and the `JwtDecoder` (verifies the signature, then runs three validators: `JwtTimestampValidator(Duration.ZERO)`, which rejects expired tokens with no grace period, `JwtIssuerValidator`, and `RevokedTokenValidator`). `secretKey(properties)` turns the secret text into a key |
| `RevokedTokenValidator` | Fails validation when the token's `jti` exists in `revoked_tokens` (one indexed lookup per request) |
| `SecurityConfig` | The `SecurityFilterChain`. CSRF is off and sessions are stateless (no cookies). Public: `POST /api/v1/auth/register`, `POST /api/v1/auth/login`, `/actuator/health`. `/api/v1/admin/**` needs `ROLE_ADMIN`. Everything else needs a valid token. Also defines the `PasswordEncoder` bean (`BCryptPasswordEncoder`) and the converter that maps the `roles` claim to `ROLE_` authorities |
| `JsonAuthenticationEntryPoint` | Writes the 401 `ApiError` JSON with `WWW-Authenticate: Bearer`. The message is generic so it does not reveal why a token was rejected |
| `JsonAccessDeniedHandler` | Writes the 403 `ApiError` JSON |
| `JwtCurrentUserProvider` | `currentUserId()` reads the authenticated JWT from the security context and returns its `sub` as a `Long`; throws 401 otherwise |

#### `auth/` package

| File | Contents |
|---|---|
| `entity/RevokedToken` | Table `revoked_tokens`. Fields `jti` (primary key, assigned by the app), `expiresAt`, `revokedAt` (set in the constructor) |
| `repository/RevokedTokenRepository` | `existsById(jti)` (inherited) for the denylist check; `deleteExpired(now)` bulk-deletes rows whose `expiresAt` is before `now` and returns how many |
| `service/RevokedTokenCleanup` | `purgeExpired()`, run by `@Scheduled` one minute after startup and then every hour, calls `deleteExpired`. Keeps the denylist small |
| `dto/RegisterRequest` | `email` (valid, max 255), `username` (3 to 50 characters: letters, digits, `.`, `_`, `-`), `password` (8 to 72). `toString()` masks the password |
| `dto/LoginRequest` | `email`, `password`. `toString()` masks the password |
| `dto/AuthResponse` | `accessToken`, `tokenType` (always `Bearer`), `expiresIn` (seconds), `user` (a `UserResponse`) |
| `service/TokenService` | `issue(User)` builds the claims above, signs them and returns `IssuedToken(value, expiresAt, expiresInSeconds)` |
| `service/AuthService` | See the table below |
| `controller/AuthController` | `POST /api/v1/auth/register` (201), `POST /login`, `POST /logout` (204; takes the `Jwt` from the security context with `@AuthenticationPrincipal`), `GET /me` |

`AuthService` methods:

| Method | Meaning |
|---|---|
| `register(request)` | Rejects passwords over 72 bytes (400), lower-cases and trims the email, rejects an existing email or username (409), stores the BCrypt hash with role USER and returns a `UserResponse`. The password is never stored or returned |
| `login(request)` | Finds the user by email and checks the password. An unknown email and a wrong password both give `401 "Invalid email or password"`. For an unknown email it still compares against a dummy hash (`dummyHash`), so response time does not reveal which emails exist |
| `logout(jwt)` | Saves the token's `jti` and expiry in `revoked_tokens`, so this token is rejected from now on |
| `me(userId)` | Returns the caller's profile; 401 if the user no longer exists |

#### `user/` additions

| File | Contents |
|---|---|
| `dto/UserResponse` | `id`, `email`, `username`, `role`, `createdAt`. Never includes the password hash. `from(User)` |
| `service/UserService` | `listAll(pageable)` returns a page of all users |
| `controller/AdminUserController` | `GET /api/v1/admin/users` with `page`, `size`, `sort` (`createdAt`, `username`, `email`). Only global ADMIN users get past `SecurityConfig` |

#### `config/SchedulingConfig.java`

`@EnableScheduling` switches on `@Scheduled` methods; it is what lets `RevokedTokenCleanup` run.

#### Removed in Milestone 4

`security/HeaderCurrentUserProvider.java` (the temporary `X-User-Id` header login) and `docs/dev-seed.sql`.

### Comments, activity history and notifications (Milestone 5)

How it fits together: `TaskService` and `CommentService` change the data and, inside the same transaction, call `ActivityService.record(...)` (history) and `NotificationService` (notifications). The read endpoints list them. No database migration was needed: the tables came with Milestone 2.

**`common/text/Texts.java`**: `truncate(text, max)` shortens text to `max` characters and ends it with `...` when something was cut. Used for activity details, comment previews and notification messages so they always fit their column.

**`task/service/TaskAccessService.java`**: `require(taskId, userId)` loads a task and checks the caller belongs to its project; a missing task and a non-member both give 404 "Task not found". Returns `TaskAccess(task, member)`, the task plus the caller's membership (which holds their user and project role). Used by the comment and activity services.

**Changes to `TaskService`**: the constructor now also takes `ActivityService` and `NotificationService`. `create` records `TASK_CREATED` (and `TASK_ASSIGNED` plus a notification if an assignee was given). `update` remembers the old status, priority and assignee id, saves, and then `recordChanges(...)` compares old and new values so only real changes create history; a status change notifies, a new assignee is notified, a priority change only records history. `idOf(user)` returns a user's id or null.

#### `comment/`

| File | Contents |
|---|---|
| `dto/CreateCommentRequest` | `body` (not blank, max 5000) |
| `dto/CommentResponse` | `id`, `taskId`, `author` (`UserSummary`), `body`, `createdAt`. `from(TaskComment)` |
| `service/CommentService` | `add(userId, taskId, request)`: any project member, including VIEWER, may comment. Saves the trimmed comment, records `COMMENT_ADDED` (details: first 100 characters, `ACTIVITY_PREVIEW_LENGTH`) and calls `notifications.commentAdded`. `list(userId, taskId, pageable)`: one page, membership required |
| `controller/CommentController` | `POST /api/v1/tasks/{taskId}/comments` (201); `GET` with `page`, `size`, always oldest first |

#### `activity/`

| File | Contents |
|---|---|
| `dto/ActivityResponse` | `id`, `taskId`, `projectId`, `actor` (`UserSummary`), `action`, `details`, `createdAt`. `from(TaskActivity)` |
| `service/ActivityService` | `record(task, actor, action, details)`: saves one history row; `@Transactional(propagation = MANDATORY)` means it must be called inside an existing transaction, so history is committed or rolled back together with the change it describes; details are cut to 500 characters. `list(userId, taskId, pageable)`: one page, membership required |
| `controller/ActivityController` | `GET /api/v1/tasks/{taskId}/activity` with `page`, `size`, always newest first |

What is recorded:

| Action | When | Details |
|---|---|---|
| `TASK_CREATED` | Task created | The title |
| `TASK_ASSIGNED` | Assignee set, changed or removed | `Assigned to <username>` or `Unassigned` |
| `STATUS_CHANGED` | Status really changes | `TODO -> IN_PROGRESS` |
| `PRIORITY_CHANGED` | Priority really changes | `MEDIUM -> HIGH` |
| `COMMENT_ADDED` | Comment added | First 100 characters of the comment |

#### `notification/`

| File | Contents |
|---|---|
| `dto/NotificationResponse` | `id`, `taskId` (null if the task was deleted), `type`, `message`, `read`, `readAt`, `createdAt` |
| `dto/UnreadCountResponse` | `unreadCount` |
| `controller/NotificationController` | `GET /api/v1/notifications` (`unreadOnly`, `page`, `size`; newest first), `GET /unread-count`, `PATCH /{notificationId}/read` |

`service/NotificationService` methods:

| Method | Meaning |
|---|---|
| `taskAssigned(task, actor, assignee)` | Notifies the new assignee, unless they assigned the task to themselves |
| `statusChanged(task, actor, from, to)` | Notifies the task's assignee and creator (message: `<actor> changed "<title>" from X to Y`) |
| `commentAdded(task, actor)` | Notifies the task's assignee and creator |
| `list(userId, unreadOnly, pageable)` | The caller's own notifications as a page |
| `markRead(userId, notificationId)` | Marks the caller's notification read. Someone else's or a missing one gives 404. Calling twice keeps the first `readAt` (idempotent) |
| `unreadCount(userId)` | Number of unread notifications |
| `recipients(task, actor)` (private) | Assignee and creator, without duplicates, without the actor, and only people who are still project members |
| `save(...)` (private) | Creates the `Notification` row, shortening the message to 500 characters |

In Milestone 5 the create methods run inside the request's transaction. Milestone 6 moves them to a background step after the transaction commits.

---

## 6. Java code: tests

Run all with `mvn test`, or from IntelliJ. They use the real PostgreSQL database `asyncflow_test`, and each test rolls back its changes.

### `AsyncFlowApplicationTests.java`

`contextLoads()`: starts the whole application with the `test` profile. It passes only if the database connection works, Flyway migrates, and Hibernate's schema validation accepts every entity.

### `persistence/RepositoryTestBase.java`

Abstract base class for repository tests.

| Member | Meaning |
|---|---|
| `@DataJpaTest` | Starts only the JPA layer (entities, repositories, Flyway) and wraps each test in a transaction that is rolled back |
| `@AutoConfigureTestDatabase(replace = NONE)` | Don't swap in an in-memory database; use the configured PostgreSQL |
| `@ActiveProfiles("test")` | Use `application-test.yml` |
| `em` (`TestEntityManager`) | Saves and clears entities directly in tests |
| `persistUser(name)` | Saves a user with email `name@example.com` and role USER |
| `persistProject(owner)` | Saves a project owned by that user |
| `persistTask(project, creator, title)` | Saves a task |

### `persistence/UserRepositoryTest.java`

| Test | What it checks |
|---|---|
| `savesAndFindsUserByEmail` | A saved user can be found by email and username |
| `emailUniquenessIsCaseInsensitive` | Saving `ALICE@example.com` after `alice@example.com` is rejected |
| `usernameMustBeUnique` | Two users cannot share a username |
| `timestampsAreSetOnCreate` | `createdAt` and `updatedAt` are filled automatically |

### `persistence/ProjectRepositoryTest.java`

| Test | What it checks |
|---|---|
| `userCannotBeAddedToTheSameProjectTwice` | The unique constraint blocks duplicate memberships |
| `findsMembershipByProjectAndUser` | Lookup returns the role; a non-member is not found |
| `listsOnlyProjectsTheUserBelongsTo` | The "my projects" query returns only the user's own projects |
| `deletingProjectCascadesToTasksAndMembers` | Deleting a project removes its tasks and memberships |

### `persistence/TaskRepositoryTest.java`

| Test | What it checks |
|---|---|
| `newTaskGetsDefaultsAndVersion` | New tasks start as `TODO`, `MEDIUM`, version 0, with a creation time |
| `staleUpdateIsRejectedByOptimisticLocking` | If the row's version is bumped behind the app's back, saving the old copy fails with `ObjectOptimisticLockingFailureException` |
| `pagesTasksOfOneProjectOnly` | Paging returns 2 of 3 tasks for the right project, sorted newest first, and excludes other projects |

### `persistence/NotificationRepositoryTest.java`

| Test | What it checks |
|---|---|
| `countsOnlyUnreadNotificationsOfTheRecipient` | Read notifications and other users' notifications are not counted |
| `deletingTaskKeepsNotificationButClearsTaskReference` | Deleting a task leaves the notification with a null task |

### `project/service/ProjectMemberServiceTest.java` (unit test, Mockito)

Repositories are mocked, so only the business rules are tested.

| Test | What it checks |
|---|---|
| `adminCannotGrantAdminRole` | An ADMIN trying to grant ADMIN gets 403 and nothing is saved |
| `ownerRoleCannotBeGranted` | Granting OWNER is rejected with 400 |
| `plainMemberCannotAddMembers` | A MEMBER cannot add members (403) |
| `ownerCannotBeRemoved` | The owner cannot be removed (400) |
| `memberCanLeaveAndTheirTasksAreUnassigned` | A member can remove themselves, and their tasks are unassigned |
| `plainMemberCannotRemoveOthers` | A MEMBER cannot remove another member (403) |
| `adminCannotRemoveAnotherAdmin` | Only the owner can remove an ADMIN (403) |

### `task/service/TaskServiceTest.java` (unit test, Mockito)

| Test | What it checks |
|---|---|
| `viewerCannotCreateTask` | VIEWER gets 403 and nothing is saved |
| `memberCreatesTaskAsTodoWithDefaultPriority` | Title is trimmed; status TODO, priority MEDIUM, creator is the caller |
| `assigneeMustBeProjectMember` | Assigning a non-member gives 400 |
| `nonMemberSeesTaskAsNotFound` | A non-member reading a task gets 404 |
| `staleVersionIsRejectedWithConflict` | A different `version` gives 409 and nothing is saved |
| `updateWithCurrentVersionAppliesChange` | A matching version applies the change and saves |
| `emptyPatchIsRejected` | A PATCH with only `version` gives 400 |
| `memberCannotDeleteSomeoneElsesTask` | A MEMBER deleting another user's task gets 403 |
| `creatorMemberCanDeleteOwnTask` | A MEMBER can delete a task they created |
| `adminCanDeleteAnyTask` | An ADMIN can delete any task |
| `createRecordsTheCreationInTheHistory` | Creating a task records `TASK_CREATED` with the trimmed title and sends no notification |
| `createWithAssigneeRecordsAssignmentAndNotifiesTheAssignee` | Creating with an assignee records `TASK_ASSIGNED` and calls `taskAssigned` |
| `statusChangeIsRecordedAndNotified` | A status change records `TODO -> IN_PROGRESS` and calls `statusChanged` |
| `priorityChangeIsRecordedButDoesNotNotify` | A priority change records `MEDIUM -> HIGH` and sends no notification |
| `settingTheSameStatusAgainWritesNothingToTheHistory` | Sending the current status records nothing |

(From Milestone 5 the test creates `TaskService` with mocked `ActivityService` and `NotificationService`.)

### `api/ProjectTaskApiTest.java` (integration test)

Starts the whole application and calls the real HTTP endpoints through MockMvc, against the PostgreSQL test database. The class is `@Transactional`, so everything is rolled back after each test. `@BeforeEach` creates four users (owner, member, viewer, outsider) with random suffixes so names never clash. Helper methods: `call` (adds a `Bearer` token for the acting user, created with `TokenService`, and the JSON body), `createProject`, `addMember`, `createTask`, `idOf` (reads `id` from a response).

| Test | What it checks |
|---|---|
| `requestWithoutTokenIsUnauthorized` | No token gives 401 with the error JSON |
| `blankProjectNameReturnsFieldErrors` | A blank name gives 400 with `fieldErrors` naming `name` |
| `malformedJsonReturnsBadRequest` | Broken JSON gives 400 |
| `unknownPathReturnsNotFoundJson` | An unknown URL gives 404 in the error format (not 500) |
| `creatorBecomesOwnerAndSeesProjectInTheirList` | The creator is OWNER; other users see no projects |
| `onlyOwnerCanUpdateOrDeleteProject` | An ADMIN gets 403; the owner can update and delete; the project is then 404 |
| `addingMembersEnforcesRules` | Duplicate 409, OWNER role 400, non-manager 403, unknown email 404, member list correct |
| `outsiderCannotSeeOrChangeAnythingInAProject` | A non-member gets 404 on every project and task endpoint (cross-project access prevention) |
| `viewerCanReadButNotWriteTasks` | VIEWER can read; create, update and delete give 403 |
| `taskCanOnlyBeAssignedToNonViewerMembers` | Assigning a member works; a viewer or outsider gives 400 |
| `listFiltersPagesAndSorts` | Filters by priority, assignee, due dates and status; paging totals; sort by title |
| `invalidFilterAndSortValuesReturnBadRequest` | Bad enum, sort field, page size and date range give 400 |
| `staleVersionOnUpdateReturnsConflict` | Update increments the version; reusing the old version gives 409; an empty PATCH gives 400 |
| `memberCanOnlyDeleteTheirOwnTasks` | A MEMBER can delete only their own tasks; the owner can delete any |

### `auth/AuthServiceTest.java` (unit test, Mockito)

Uses a real `BCryptPasswordEncoder` with a low cost (fast) and mocked repositories.

| Test | What it checks |
|---|---|
| `registerNormalisesEmailAndStoresOnlyTheHash` | Email is trimmed and lower-cased, role is USER, the stored value is a BCrypt hash that matches the password |
| `registerRejectsDuplicateEmail` | An existing email gives 409 and nothing is saved |
| `registerRejectsPasswordLongerThan72Bytes` | A 73-byte password gives 400 |
| `loginWithWrongPasswordIsUnauthorized` | 401 "Invalid email or password" |
| `loginWithUnknownEmailGivesTheSameError` | The same 401 and the same message as a wrong password |
| `loginWithCorrectPasswordReturnsTokenAndProfile` | Returns the token, type `Bearer`, lifetime and the user |
| `logoutStoresTheTokenIdUntilItExpires` | The token's `jti` and expiry are saved to the denylist |

### `auth/AuthApiTest.java` (integration test)

Runs through the real security filter chain and PostgreSQL; rolled back after each test. Helpers: `register`, `login`, `saveUser` (stores a real BCrypt hash), `uniqueName`, and `craft` (builds a signed token with chosen issuer, signing key and times so bad tokens can be tested).

| Test | What it checks |
|---|---|
| `registerCreatesUserAndStoresOnlyAHash` | 201; email lower-cased; no password or hash in the response; the database holds a BCrypt hash |
| `duplicateEmailOrUsernameIsRejected` | Duplicate email (any case) and duplicate username give 409 |
| `invalidRegistrationReturnsFieldErrors` | Bad email, username and password give 400 with three field errors |
| `loginReturnsATokenThatWorksOnProtectedEndpoints` | Login returns a token; `GET /auth/me` with it returns the user |
| `wrongPasswordAndUnknownEmailGiveTheSameResponse` | Both give 401 with the same message |
| `missingOrGarbageTokenIsRejected` | No token, a garbage token and a non-Bearer header all give 401 |
| `expiredTokenIsRejectedEvenJustAfterExpiry` | A token that expired 5 seconds ago is rejected (no grace period) |
| `tokenWithWrongIssuerOrWrongSignatureIsRejected` | A forged issuer, or a token signed with another key, gives 401 |
| `logoutRevokesOnlyTheTokenThatWasUsed` | After logout that token gives 401; another token of the same user still works |
| `adminEndpointRequiresTheAdminRole` | USER gets 403, ADMIN gets 200, no token gets 401 |
| `onlyTheHealthEndpointIsPublic` | Health works without a token; other actuator paths need a token and are not exposed anyway |

### `notification/service/NotificationServiceTest.java` (unit test, Mockito)

| Test | What it checks |
|---|---|
| `statusChangeNotifiesAssigneeAndCreatorButNotTheActor` | Two notifications, to the assignee and the creator, with the right type and message |
| `actorIsNeverNotifiedAboutTheirOwnAction` | If the actor is the only related person, nothing is saved |
| `aCreatorWhoLeftTheProjectIsSkipped` | Only people who are still project members receive notifications |
| `assigningATaskToYourselfCreatesNothing` | No self-notification |
| `assigneeReceivesAnAssignmentNotification` | One `TASK_ASSIGNED` notification to the assignee |
| `markReadRejectsSomeoneElsesNotification` | 404 for another user's notification |
| `markReadKeepsTheFirstReadTimeWhenCalledTwice` | Marking read twice does not change `readAt` |

### `comment/service/CommentServiceTest.java` (unit test, Mockito)

| Test | What it checks |
|---|---|
| `aViewerCanComment` | A VIEWER's comment is saved, trimmed, recorded in the history and notified |
| `aNonMemberGetsNotFoundAndNothingIsSaved` | 404 and nothing saved |
| `longCommentsAreShortenedInTheHistory` | A 300-character comment becomes a 100-character preview ending in `...` |

### `persistence/CollaborationRepositoryTest.java` (repository test)

| Test | What it checks |
|---|---|
| `commentsArePagedOldestFirstWithTheirAuthors` | Paging and ordering of comments; authors are available |
| `commentsOfOtherTasksAreNotReturned` | Comments are filtered by task |
| `activityIsReturnedNewestFirst` | History order with the id tie-breaker |
| `unreadFilterExcludesReadNotifications` | `findByRecipientIdAndReadAtIsNull` only returns unread ones |

### `api/CollaborationApiTest.java` (integration test)

Same setup as `ProjectTaskApiTest` (real HTTP layer, security, PostgreSQL, rolled back after each test, four users: owner, member, viewer, outsider). `expectUnread(user, n)` asserts a user's unread count.

| Test | What it checks |
|---|---|
| `everyMemberCanCommentIncludingViewersButOutsidersCannot` | Viewer can comment; members can read; outsiders get 404 |
| `invalidCommentsAreRejected` | Blank and over-long bodies give 400; unknown task gives 404 |
| `commentsAreListedOldestFirstAndPaged` | Order and paging of comments |
| `activityRecordsTheTaskLifecycleNewestFirst` | Five history entries with the right details and newest first; a no-op update adds nothing |
| `outsidersCannotReadActivity` | 404 for non-members |
| `notificationsFollowTheRecipientRulesAndStayPrivate` | Full scenario: who is notified for assignment, status change and comment; newest first; marking read (and not someone else's); unread count and `unreadOnly` filter |
| `notificationEndpointsRequireAToken` | 401 without a token |

---

## 7. Annotation and concept glossary

| Term | Meaning |
|---|---|
| `@Entity` | This class maps to a database table |
| `@Table(name = ...)` | The table name |
| `@Id` | The primary key field |
| `@GeneratedValue(IDENTITY)` | The database generates the ID (`BIGSERIAL`) |
| `@Column` | Maps a field to a column; `nullable`, `length`, `updatable` and `columnDefinition` tune it |
| `@Enumerated(EnumType.STRING)` | Stores an enum as its name (`"TODO"`) rather than a number, so reordering the enum can't corrupt data |
| `@ManyToOne(fetch = LAZY)` | Many rows point to one row of another table; `LAZY` loads the related row only when it is used |
| `@JoinColumn(name = ...)` | The foreign-key column |
| `@MappedSuperclass` | A parent class whose fields are copied into its children's tables |
| `@PrePersist` / `@PreUpdate` | Methods run just before an insert or an update |
| `@Version` | Optimistic locking counter |
| `Instant` | A UTC point in time, stored as `TIMESTAMPTZ` |
| `LocalDate` | A date without a time, stored as `DATE` |
| `JpaRepository<T, ID>` | Spring Data interface that provides CRUD methods without any implementation code |
| Derived query | A method like `findByProjectIdAndUserId` is turned into SQL from its name; `project.id` is reached via `ProjectId` |
| `Pageable` / `Page` | Input and output types for paging and sorting |
| `join fetch` | JPQL keyword to load a relation in the same query, preventing N+1 queries |
| N+1 problem | One query to load N rows, then N extra queries to load each row's relation |
| Flyway | Applies versioned SQL scripts and records them in `flyway_schema_history` |
| Optimistic locking | Detect conflicting concurrent updates by comparing a version number, with no database row locks |
| Cascade delete | The database deletes child rows automatically when the parent is deleted |
| `@DataJpaTest` | Test slice that loads only the persistence layer |
| Profile | A named configuration set (`local`, `test`) chosen by `spring.profiles.active` or `spring.profiles.default` |
| DTO (data transfer object) | A class that carries data in or out of the API, separate from the database entity, so internal fields (like `passwordHash`) are never exposed |
| Java `record` | A compact immutable class: `record UserSummary(Long id, String username)` generates the constructor, getters (`id()`, `username()`), `equals`, `hashCode` and `toString` |
| Bean Validation | Annotations such as `@NotBlank`, `@Size`, `@Email`, `@NotNull` and `@Pattern` on DTO fields; `@Valid` on a controller parameter triggers them |
| `@RestController` / `@RequestMapping` | Marks a class that handles HTTP requests and returns JSON, and sets its base URL path |
| `@GetMapping`, `@PostMapping`, `@PatchMapping`, `@DeleteMapping` | Map a method to an HTTP verb and path |
| `@PathVariable` / `@RequestParam` / `@RequestBody` | Read a value from the URL path, the query string, or the JSON body |
| `@RestControllerAdvice` | A class whose `@ExceptionHandler` methods handle exceptions for all controllers |
| `@Service` / `@Transactional` | Marks business logic; `@Transactional` runs a method in one database transaction (rolled back on an unchecked exception). `readOnly = true` is for reads |
| Constructor injection | Dependencies are passed to the constructor and Spring supplies them; this keeps classes easy to unit test |
| PATCH vs PUT | PATCH changes only the fields sent; PUT replaces the whole resource |
| 401 / 403 / 404 | 401: not identified. 403: identified but not allowed. 404: not found (also used for projects you don't belong to, so their existence stays hidden) |
| Specification | A reusable, composable WHERE-clause object from Spring Data JPA, used to build filters only for the parameters supplied |
| `@EntityGraph` | Tells JPA which lazy relations to load in the same query, avoiding N+1 |
| Optimistic locking in the API | The client sends the `version` it read; a mismatch returns 409 instead of overwriting someone else's change |
| Mockito (`@Mock`, `when`, `verify`) | Creates fake dependencies for unit tests; `when(...).thenReturn(...)` sets their answers, `verify(...)` checks they were called |
| MockMvc | Calls controllers as if over HTTP, without starting a real server |
| `@SpringBootTest` + `@Transactional` | Starts the full app for the test and rolls back everything the test did |
| JWT (JSON Web Token) | A signed text token: header, claims and signature. Anyone can read the claims, but only the holder of the secret can create a valid signature |
| Claim | A field inside a token: `sub` (subject, the user id), `iss` (issuer), `iat` (issued at), `exp` (expiry), `jti` (unique token id), plus custom ones such as `roles` |
| HS256 | HMAC with SHA-256: signing and verifying with the same shared secret (a public/private key pair would use RS256 instead) |
| Bearer token | A token sent as `Authorization: Bearer <token>`; whoever holds it is treated as the user, so it must be kept private |
| BCrypt | A deliberately slow, salted password hash. The same password hashes to a different value each time; `matches` checks a password against a stored hash |
| Authentication vs authorization | Authentication: who are you (login, token). Authorization: what may you do (roles, project permissions) |
| `SecurityFilterChain` | The list of rules and filters Spring Security applies to every HTTP request, defined in `SecurityConfig` |
| Stateless / CSRF | Stateless: the server keeps no login session, every request carries its own token. CSRF attacks rely on browser cookies, so they do not apply to this API |
| Resource server | An API that accepts and validates tokens (here with a shared secret; later an identity provider such as Keycloak or Entra ID can issue them) |
| Denylist (revocation list) | Ids of tokens that were logged out before they expired; every request is checked against it |
| `@Scheduled` | Runs a method on a timer; needs `@EnableScheduling` |
| `@ConfigurationProperties` | Binds settings such as `app.jwt.*` to a typed class and can validate them at startup |
| `@AuthenticationPrincipal` | Injects the logged-in principal (here the `Jwt`) into a controller method |
| Timing attack | Learning secrets from response time; login compares against a dummy hash for unknown emails so both cases take about the same time |
| `Propagation.MANDATORY` | The method must be called inside an existing transaction (it throws otherwise). Used by `ActivityService.record` so a history row can never be saved without its change |
| Activity log / audit trail | An append-only record of who did what and when, never edited, used to explain how data reached its current state |
| Idempotent | Doing it twice has the same effect as once (marking a notification read twice keeps the first read time) |
| Tie-breaker sort | A second sort column (`id`) that makes ordering and paging deterministic when many rows share the same value |
| In-app notification | A row in the database that the user fetches through the API, as opposed to an email or push message |
