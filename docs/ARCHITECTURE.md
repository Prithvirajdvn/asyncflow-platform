# AsyncFlow: architecture and design decisions

This document explains how AsyncFlow is built and why, in plain language. It is meant for reading before a backend interview:
every section ends with the trade-off, because "why" and "what is the downside" are the questions you will be asked.

## 1. The shape of the system

One Spring Boot application (a **modular monolith**) talking to one PostgreSQL database. There is no message broker and no cache yet.

```
 client ──HTTP──►  CorrelationIdFilter ─► Spring Security (JWT check) ─► Controller ─► Service ─► Repository ─► PostgreSQL
                                                                            │            │
                                                          validation (@Valid)│            ├─► ActivityService (same transaction)
                                                          JSON errors  ◄────┘            └─► publishes TaskNotificationEvent
                                                          (GlobalExceptionHandler)                      │ after commit
                                                                                                         ▼
                                                                   bounded thread pool ─► NotificationEventListener ─► NotificationCreator ─► PostgreSQL
```

Request lifecycle, step by step:
1. `CorrelationIdFilter` gives the request an id (shown in every log line).
2. Spring Security validates the JWT (signature, issuer, expiry, logout denylist) and rejects bad requests with a JSON 401/403.
3. The controller binds and validates the JSON body (Bean Validation) and asks `CurrentUserProvider` who the caller is.
4. The service runs inside one transaction: it checks the caller's **project role**, applies the business rules, saves the change and the activity-history row, and publishes an event.
5. The response is sent. After the commit, a background thread creates notifications.
6. Any exception on the way becomes the same JSON error shape in one place (`GlobalExceptionHandler`).

## 2. Layers and packages

Code is grouped **by feature** (`project`, `task`, `comment`, ...), and inside a feature by layer:

| Layer | Responsibility | Must not |
|---|---|---|
| `controller` | HTTP: URLs, status codes, validation, reading the caller | contain business rules or touch repositories |
| `service` | Business rules, permission checks, transaction boundaries | know about HTTP |
| `repository` | Database access (Spring Data) | contain rules |
| `entity` | Mapping to tables | be returned from the API |
| `dto` | The shapes of requests and responses (Java records) | carry behaviour beyond mapping |

Why by feature: everything about "tasks" is in one place, and a feature could become its own service later. Trade-off: shared
rules (project access) live in one feature (`ProjectAccessService`) that others depend on, so the packages are not fully independent.

## 3. Data model and integrity

Eight tables: `users`, `projects`, `project_members`, `tasks`, `task_comments`, `task_activity`, `notifications`, `revoked_tokens`.

- **Flyway owns the schema** (versioned SQL files); Hibernate is set to `validate`, so the application fails at startup if entities and tables disagree. Trade-off: every schema change needs a migration file, which is the point.
- **The database enforces the rules too:** foreign keys, unique constraints (including case-insensitive email), `CHECK` constraints on every enum column, and cascade rules (deleting a project removes its tasks, comments and history; notifications survive with the task reference cleared).
- **Optimistic locking:** `tasks.version`. The API requires the client to send the version it read; a mismatch is a `409`. Hibernate's own version check is the second line of defence for races. Trade-off: the client must retry on conflict, but no row locks are held.
- **Indexes** match the queries (project + status/priority/due date, assignee, unread notifications as a partial index).

## 4. Decisions and trade-offs

| Decision | Why | Trade-off |
|---|---|---|
| Modular monolith | One deployable, simple transactions, easy to run and debug | Scales as a unit; features are separated only by discipline |
| DTO records, never entities | No accidental exposure (password hashes), no lazy-loading surprises, stable API | Mapping code |
| `open-in-view: false`, lazy relations, `join fetch` / `@EntityGraph` | No hidden queries in the web layer; explicit fetching avoids N+1 | Services must map to DTOs inside the transaction |
| Project access checked in the service layer (`ProjectAccessService`) | One place decides who may do what, and it is unit-testable | Every service method must remember to call it (tests cover this) |
| `404` for non-members, `403` for members without the role | Does not reveal that someone else's project exists | A genuinely missing project and a forbidden one look the same to outsiders |
| Stateless JWT (HS256) with a denylist for logout | No server session; works across several instances | A token cannot be recalled except through the denylist; one extra indexed lookup per request; no refresh tokens yet |
| BCrypt, same error for unknown email and wrong password, dummy hash comparison | Slow hashing, no user enumeration, similar timing | Registration still reveals that an email exists (needed for a clear 409) |
| Specifications for task filters, sort-field whitelist, page size cap | Dynamic filters without string-built SQL; clients cannot sort by `passwordHash` or request a million rows | Sorting by priority/status is alphabetical, not logical, so it is not offered |
| Activity history written synchronously in the same transaction | An audit trail must never disagree with the data | Slightly slower writes |
| Notifications created asynchronously after commit | The response does not wait for nonessential work; no notification for a rolled-back change | In-memory work is lost on a crash (see section 6) |
| One error format with generic messages for 401 and 500 | Clients handle one shape; no stack traces or internals leak | Debugging needs the logs (correlation id links them) |
| Configuration from environment variables; startup fails without a valid `JWT_SECRET` | The same jar runs anywhere; no insecure default secret | One more thing to set |
| Tests against real PostgreSQL, not H2 | Constraints, cascades, `lower(email)` indexes and JPQL behave as in production | Tests need a database; the few tests that must commit clean up after themselves |

## 5. Concurrency

- **Two edits of the same task:** optimistic locking (explained above).
- **Two registrations with the same email:** the unique index decides; the loser gets a `409`.
- **A member leaves while tasks are assigned to them:** their tasks are unassigned in the same transaction.
- **Background work vs. deletes:** if a task is deleted before the notification step runs, the step skips it.

## 6. Asynchronous processing and its honest limits

The full explanation is in `docs/ASYNC_PROCESSING.md`. The short version for an interview:

- `@Async` + `@TransactionalEventListener(AFTER_COMMIT)` + a **bounded** `ThreadPoolTaskExecutor`: no thread per request, a fixed queue, and a defined behaviour (drop or caller-runs, always logged and counted) when it is full.
- It is **not durable**: queued work disappears on a crash or restart. That is acceptable for in-app notifications and is the reason the next step is a **transactional outbox** feeding RabbitMQ with retries and a dead-letter queue. The event already has the right shape (immutable, plain ids).
- Self-invocation is avoided by design (events cross beans), and the correlation id is copied to the background thread so a request can be traced end to end.

## 7. Security posture

What is in place:
- Everything needs a valid token except register, login and the health check (a test walks through the endpoints and actuator paths to prove it).
- Passwords: BCrypt, length limits (BCrypt only uses 72 bytes). Secrets: environment only; the app refuses a missing or short signing secret.
- Tokens: short-lived, signature, issuer and expiry checked with no grace period, revocable on logout, never accepted from the query string.
- Responses: no stack traces or class names, protective headers (`nosniff`, `X-Frame-Options`, no-cache), log injection prevented by validating the correlation id, only `health` and `info` actuator endpoints.
- Authorization: global role for admin endpoints, project role for everything else, and users can only see their own notifications.

Known gaps (deliberately left out of phase 1):
- No **rate limiting or account lockout**: login can be brute-forced. Needs a gateway or a filter (for example Bucket4j) and monitoring.
- No **refresh tokens**: users log in again when the token expires.
- No email verification, password reset or password-strength rules beyond length.
- No CORS configuration (a browser front end on another origin will need it) and no HTTPS inside the app (terminate it at the proxy).
- A role change does not affect tokens already issued until they expire.
- The signing secret is symmetric; for several services or SSO, switch to an identity provider (Keycloak or Entra ID) and asymmetric keys. The `CurrentUserProvider` and the resource-server setup are where that plugs in.

## 8. Testing strategy

About 160 tests in four groups:

| Group | What it covers | Tools |
|---|---|---|
| Unit tests (about 90) | Business rules in the services, error mapping, pagination rules, executor behaviour, configuration validation | JUnit 5, Mockito, AssertJ |
| Repository tests | Mappings, constraints, cascades, optimistic locking, queries and dynamic filters on real PostgreSQL | `@DataJpaTest` |
| API tests | The whole stack over HTTP: authentication, authorization, cross-project access, validation, error format, security posture, comments, history | MockMvc, `@SpringBootTest` |
| Async tests | Commit-only behaviour, non-blocking responses, saturation, correlation id on the background thread | Awaitility, real commits with cleanup |

Rule of thumb used: mock only what the test is not about. Business rules are tested with mocks; anything involving SQL, security or transactions is tested against the real thing.

## 9. Scaling and next steps

- **Several instances:** the stateless design works behind a load balancer. The logout denylist is in the database, so every instance sees it. The cleanup job and the notification pool run per instance (harmless duplication).
- **Durable notifications:** transactional outbox, relay to RabbitMQ, idempotent consumer, retries and a dead-letter queue.
- **Performance:** a short-lived cache for the denylist check, or a Bloom filter in front of it; read replicas if reads dominate; keyset pagination for very large lists.
- **Operations:** metrics (Micrometer and a dashboard), structured JSON logs, health probes for Kubernetes, a container image, CI running `mvn verify`.
- **Product:** refresh tokens, rate limiting, SSO (Keycloak or Entra ID), email verification, file attachments.

## 10. Questions to practise

1. *How do you stop one user reading another user's project?* Every service call starts with `ProjectAccessService`; non-members get 404; there are tests for every endpoint.
2. *What happens if two users edit the same task at once?* Optimistic locking with a `version`; the second gets 409 and must reload.
3. *How does logout work with JWTs?* The token's `jti` goes into a denylist until it would have expired; the decoder rejects it. State the limits: only that token, one lookup per request.
4. *Why are notifications asynchronous, and what can go wrong?* Nonessential work should not slow the response; it runs after commit so rollbacks cannot leak; but it is in memory, so a crash loses it. The fix is an outbox.
5. *Why not call the `@Async` method from the same class?* The proxy would be bypassed and it would run synchronously.
6. *How do you avoid N+1 queries?* Lazy relations plus `join fetch` and `@EntityGraph` in the queries that need related data; DTOs are built inside the transaction.
7. *Why Flyway and `ddl-auto: validate`?* Schema changes are reviewed, versioned and repeatable; Hibernate only checks.
8. *How do you prevent user enumeration at login?* Same message for unknown email and wrong password, and a dummy hash comparison so timing is similar.
9. *What would you change to run on AWS with SSO?* Containerise, secrets from a secret manager, TLS at the load balancer, replace the JWT decoder with the identity provider's issuer URI, keep `CurrentUserProvider`.
10. *What are the weakest points today?* No rate limiting, no refresh tokens, non-durable notifications. All three are known and have a planned fix.
