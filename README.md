# AsyncFlow

A task management backend: users register and log in, create projects, invite team members with roles, track tasks, comment on them,
and get in-app notifications. It is a Java 17 / Spring Boot 3 REST API on PostgreSQL, built to run locally first and to be easy to
explain in a backend interview.

Status: **Phase 1 complete, containerized with Docker Compose** (AWS deployment guide included; SSO and a message broker are planned next).

## What it does

- **Authentication:** register, login (BCrypt + JWT), logout (token denylist), roles `USER` and `ADMIN`.
- **Projects and members:** create/update/delete projects; add, change and remove members with project roles `OWNER`, `ADMIN`, `MEMBER`, `VIEWER`; every call is checked against the caller's role in that project.
- **Tasks:** create, edit, assign, delete; status and priority; filter by status, priority, assignee and due date; paging and sorting; optimistic locking so two people cannot silently overwrite each other.
- **Comments and activity history:** comments on tasks; an audit trail of creation, assignment, status and priority changes and comments.
- **Notifications:** created in the background (`@Async`, bounded thread pool) after the database transaction commits; list, unread count, mark as read.
- **Operations:** consistent JSON errors, correlation ids in every log line, health endpoint, graceful shutdown.

## Tech stack

Java 17, Spring Boot 3.3, Maven, Spring Web, Spring Data JPA / Hibernate, Spring Security (JWT resource server), PostgreSQL, Flyway,
Bean Validation, JUnit 5, Mockito, AssertJ, Awaitility, MockMvc.

## Quick start (Windows)

**1. Install:** JDK 17 (IntelliJ can download it), Docker Desktop (with WSL 2 backend on Windows — required for tests and Compose), PostgreSQL 14+ (optional if you use Docker Compose), Postman. Maven is bundled via the Maven wrapper (`mvnw` / `mvnw.cmd`).

**2. Create the local database** (only if running without Docker; tests manage their own PostgreSQL 16 container via Testcontainers):

```sql
CREATE USER asyncflow WITH PASSWORD 'choose-a-password';
CREATE DATABASE asyncflow OWNER asyncflow;
```

**3. Configure.** Copy the template and edit it (it is git-ignored; never commit it):

```powershell
Copy-Item .env.example .env
```

Set the database password and `JWT_SECRET` (at least 32 random characters). Generate a secret in PowerShell:

```powershell
$b = New-Object byte[] 48; [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

**4. Run and test:**

```powershell
.\mvnw.cmd spring-boot:run        # or run AsyncFlowApplication in IntelliJ
.\mvnw.cmd test                   # starts a shared PostgreSQL 16 Testcontainers container (requires Docker)
```

**5. Check:** `http://localhost:8080/actuator/health` returns `{"status":"UP"}`. Tests require Docker Desktop (with **WSL 2** enabled on Windows) and no local PostgreSQL installation or `TEST_DB_*` variables.

## Configuration reference

| Setting | Default | Meaning |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | required | Main database connection |
| `JWT_SECRET` | required | Token signing secret, at least 32 characters. The app refuses to start without it |
| `JWT_ACCESS_TOKEN_TTL` | `15m` | How long a login token is valid (`15m`, `1h`, ...) |
| `SERVER_PORT` | `8080` | HTTP port |
| `SPRING_PROFILES_ACTIVE` | `local` | `local` loads `.env` and debug logging; use another name (for example `prod`) elsewhere |
| `app.async.notification.*` | see `application.yml` | Background pool: `core-pool-size`, `max-pool-size`, `queue-capacity`, `on-saturation` (`DROP`/`CALLER_RUNS`), `await-termination-seconds`. Environment form: `APP_ASYNC_NOTIFICATION_CORE_POOL_SIZE` and so on |

## Try the API

1. Import `docs/postman/AsyncFlow.postman_collection.json` into Postman.
2. Run folder **0. Setup** once (registers and logs in alice, bob and carol; tokens are saved as variables).
3. Run folders 1 to 9 in order (right-click the collection > Run). Folder 7 switches to bob for you; folder 8 checks the error cases; folder 9 holds the destructive requests (delete, remove, logout), so it runs last.
4. Change the collection variable `actingAs` (`alice`, `bob`, `carol`) to call as another user. Tokens last `JWT_ACCESS_TOKEN_TTL`; run the Login requests again after that.

Admin endpoints need the `ADMIN` role: `UPDATE users SET role = 'ADMIN' WHERE email = '...';` then log in again.

## API at a glance

Everything is under `/api/v1` and needs `Authorization: Bearer <token>` except register, login and `/actuator/health`.

| Area | Endpoints |
|---|---|
| Auth | `POST /auth/register`, `POST /auth/login`, `POST /auth/logout`, `GET /auth/me` |
| Projects | `POST /projects`, `GET /projects`, `GET/PATCH/DELETE /projects/{id}` |
| Members | `GET/POST /projects/{id}/members`, `PATCH/DELETE /projects/{id}/members/{userId}` |
| Tasks | `POST/GET /projects/{id}/tasks`, `GET/PATCH/DELETE /tasks/{id}` |
| Comments, history | `POST/GET /tasks/{id}/comments`, `GET /tasks/{id}/activity` |
| Notifications | `GET /notifications`, `GET /notifications/unread-count`, `PATCH /notifications/{id}/read` |
| Admin | `GET /admin/users` |

The full contract (bodies, filters, permissions, error format) is in `docs/API.md`.

## Documentation

| File | What it explains |
|---|---|
| `docs/API.md` | The REST contract, authentication and logout limits, the permission table, errors |
| `docs/ARCHITECTURE.md` | The design in plain language: decisions and trade-offs, security posture, known gaps, interview talking points |
| `docs/ASYNC_PROCESSING.md` | How background notifications work, what `@Async` does not guarantee, and the path to an outbox with RabbitMQ |
| `docs/PROJECT_FILES.md` | Every file, with its columns, fields and methods |

## Security notes

- Passwords are stored only as BCrypt hashes; secrets come from environment variables and are never committed.
- Tokens are short-lived HS256 JWTs; logout adds the token id to a denylist table. Known limits are in `docs/API.md`.
- Only register, login and the health check are public. Only `health` and `info` actuator endpoints exist, `info` needs a token, and health shows no details.
- Missing or non-member access returns 404 for projects, so other people's projects cannot be discovered.
- Not built yet (deliberately): rate limiting or account lockout, refresh tokens, email verification, password reset, CORS configuration. See `docs/ARCHITECTURE.md`.

## Docker and cloud readiness

The application includes a multi-stage `Dockerfile`, `docker-compose.yml`, `docker-compose.override.yml` (local loopback only — see `docs/DOCKER.md`), and a hardened production overlay `compose.prod.yml` with `Caddyfile` automatic HTTPS (see `docs/DEPLOY_EC2_DOCKER.md` for the EC2 migration runbook):
- All environment-specific values are environment variables; there is nothing to change in the code or the jar.
- Build a runnable jar: `mvn -DskipTests package`, then `java -jar target/asyncflow-0.1.0-SNAPSHOT.jar` with the variables above set and `SPRING_PROFILES_ACTIVE=prod`.
- `/actuator/health` is the health-check URL. Shutdown is graceful (running requests finish; queued background work is given time to drain).
- Terminate HTTPS in front of the application (load balancer or reverse proxy); the app itself speaks plain HTTP.
- Take `DB_PASSWORD` and `JWT_SECRET` from a secret manager, not from files.
- Flyway applies the database migrations automatically at startup.

## Troubleshooting

- `Could not resolve placeholder 'DB_URL'` or `'JWT_SECRET'`: `.env` is missing, misnamed, or the run configuration's working directory is not the project root.
- `app.jwt.secret ... must be at least 32 characters`: use a longer `JWT_SECRET`.
- `password authentication failed`: the password in `.env` does not match the database user.
- `Connection refused` to port 5432: PostgreSQL is not running (check `services.msc`).
- `401` right after logging in: the header must be exactly `Authorization: Bearer <token>`, or the token has expired.
- A notification does not show up straight after an action: it is created a moment later in the background. Look for `Created ... notification(s)` in the console.
- `Notification executor is saturated` in the log: the background pool was full and (with the default `DROP`) that work was discarded. Raise `queue-capacity` or `max-pool-size`, or use `on-saturation: CALLER_RUNS`.
- Tests fail with `release version 17 not supported`: the project is using the wrong JDK; set the SDK to 17.
- "Cannot resolve symbol" everywhere in IntelliJ: reload Maven (Maven tool window > Reload All Maven Projects).
