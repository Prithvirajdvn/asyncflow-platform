# AsyncFlow API

Base path: `/api/v1`. All bodies are JSON. Dates are ISO (`2026-11-30`), timestamps are UTC (`2026-11-30T10:15:30Z`).

## Endpoint index

| Method | Path | Who can call it |
|---|---|---|
| POST | `/auth/register` | Anyone |
| POST | `/auth/login` | Anyone |
| POST | `/auth/logout` | Logged-in user |
| GET | `/auth/me` | Logged-in user |
| GET | `/admin/users` | Global `ADMIN` |
| POST, GET | `/projects` | Logged-in user (GET lists only their projects) |
| GET | `/projects/{projectId}` | Project member |
| PATCH, DELETE | `/projects/{projectId}` | Project `OWNER` |
| GET | `/projects/{projectId}/members` | Project member |
| POST | `/projects/{projectId}/members` | `OWNER`, `ADMIN` |
| PATCH | `/projects/{projectId}/members/{userId}` | `OWNER`, `ADMIN` |
| DELETE | `/projects/{projectId}/members/{userId}` | `OWNER`, `ADMIN`; any member may remove themselves |
| POST | `/projects/{projectId}/tasks` | `OWNER`, `ADMIN`, `MEMBER` |
| GET | `/projects/{projectId}/tasks` | Project member |
| GET | `/tasks/{taskId}` | Project member |
| PATCH | `/tasks/{taskId}` | `OWNER`, `ADMIN`, `MEMBER` |
| DELETE | `/tasks/{taskId}` | `OWNER`, `ADMIN`; `MEMBER` only their own tasks |
| POST, GET | `/tasks/{taskId}/comments` | Project member (including `VIEWER`) |
| GET | `/tasks/{taskId}/activity` | Project member |
| GET | `/notifications`, `/notifications/unread-count` | Logged-in user (own notifications only) |
| PATCH | `/notifications/{notificationId}/read` | Owner of that notification |
| GET | `/actuator/health` (outside `/api/v1`) | Anyone; only `UP` or `DOWN`, no details |

## Authentication

1. `POST /auth/register` creates an account (role `USER`).
2. `POST /auth/login` returns a JWT access token.
3. Send it on every other request: `Authorization: Bearer <accessToken>`.
4. `POST /auth/logout` revokes the token that was used for the call.

Only `register`, `login` and `GET /actuator/health` work without a token. Everything else returns `401` without a valid token.

| Method and path | Auth | Body | Success |
|---|---|---|---|
| `POST /auth/register` | none | `{email, username, password}` | 201 `UserResponse` |
| `POST /auth/login` | none | `{email, password}` | 200 `{accessToken, tokenType: "Bearer", expiresIn, user}` |
| `POST /auth/logout` | token | | 204 |
| `GET /auth/me` | token | | 200 `UserResponse` |
| `GET /admin/users?page&size&sort` | token, global `ADMIN` | | 200 `PageResponse<UserResponse>` (sort: `createdAt`, `username`, `email`) |

`UserResponse`: `id, email, username, role, createdAt`. Never includes the password or its hash.

**Registration rules:** email must be valid (stored lower-case, unique ignoring case); username 3 to 50 characters from
letters, digits, `.`, `_`, `-` (unique); password 8 to 72 bytes. Duplicate email or username: `409`.

**Login:** a wrong password and an unknown email return the same `401 "Invalid email or password"`.
There is no rate limiting or account lockout yet.

### Token details

HS256-signed JWT, default lifetime 15 minutes (`JWT_ACCESS_TOKEN_TTL`). Claims: `sub` (user id), `iss`, `iat`, `exp`,
`jti` (unique token id), `username`, `roles` (for example `["USER"]`). Expired tokens are rejected immediately (no grace period).
Tokens with a wrong issuer, wrong signature or a revoked `jti` are rejected with `401`.

### Logout limitations (read this)

JWTs are stateless, so a token cannot simply be deleted. Logout stores the token's `jti` in the `revoked_tokens` table until
the token would have expired; the token is rejected from then on. This means:
- Only the token used for the logout call is revoked. Other tokens of the same user (other devices) stay valid until they expire.
- Every request costs one extra indexed database lookup (the denylist check).
- There are no refresh tokens yet: when a token expires, the user logs in again.
- A role change does not affect tokens already issued (the global role is read from the token). Project roles are
  read from the database on every request, so they take effect immediately.
- If the signing secret leaks, anyone can forge tokens. Rotate `JWT_SECRET` (this invalidates all tokens).

### Where the client should keep the token

Not in `localStorage` if the front end is a web page that could suffer from XSS. Prefer memory, or an `HttpOnly`,
`Secure`, `SameSite` cookie once a browser front end exists. Never put tokens in URLs or logs.

## Global roles

`USER` (default) and `ADMIN`. `ADMIN` is only needed for `/admin/**`; global admins get no extra access to other
people's projects. There is no endpoint to create an admin: promote one in the database, then log in again to get a token
that carries the role:

```sql
UPDATE users SET role = 'ADMIN' WHERE email = 'you@example.com';
```

## Project roles and permissions

| Action | OWNER | ADMIN | MEMBER | VIEWER |
|---|:-:|:-:|:-:|:-:|
| View project, members, tasks | yes | yes | yes | yes |
| Update or delete project | yes | no | no | no |
| Add / change / remove members | yes | yes (cannot grant, change or remove ADMIN) | no (may remove themselves) | no (may remove themselves) |
| Create and edit tasks, assign tasks | yes | yes | yes | no |
| Delete tasks | any | any | only tasks they created | no |
| Read and add comments, read task history | yes | yes | yes | yes |

Rules:
- The OWNER role is created with the project; it cannot be granted, changed or removed.
- A user who is not a member of a project gets **404** for everything in it (existence is not revealed). A member
  without the needed role gets **403**.
- A task's assignee must be a project member and not a VIEWER. Removing a member clears their task assignments.
- Deleting a project hard-deletes its members, tasks, comments and activity. Notifications are kept with their
  task reference cleared.

## Projects

| Method and path | Body | Success | Notes |
|---|---|---|---|
| `POST /projects` | `{name, description?}` | 201 `ProjectResponse` | Caller becomes OWNER |
| `GET /projects` | | 200 list | Only projects the caller belongs to, newest first |
| `GET /projects/{projectId}` | | 200 | |
| `PATCH /projects/{projectId}` | `{name?, description?}` | 200 | OWNER only; at least one field |
| `DELETE /projects/{projectId}` | | 204 | OWNER only |

`ProjectResponse`: `id, name, description, ownerId, myRole, createdAt, updatedAt`.

## Members

| Method and path | Body | Success | Notes |
|---|---|---|---|
| `GET /projects/{projectId}/members` | | 200 list | |
| `POST /projects/{projectId}/members` | `{email, role}` | 201 | role: ADMIN, MEMBER or VIEWER; 404 unknown email; 409 already a member |
| `PATCH /projects/{projectId}/members/{userId}` | `{role}` | 200 | |
| `DELETE /projects/{projectId}/members/{userId}` | | 204 | Owner cannot be removed |

`MemberResponse`: `userId, username, email, role, joinedAt`.

## Tasks

| Method and path | Body | Success |
|---|---|---|
| `POST /projects/{projectId}/tasks` | `{title, description?, priority?, assigneeId?, dueDate?}` | 201 `TaskResponse` (status starts as TODO) |
| `GET /projects/{projectId}/tasks` | query parameters below | 200 `PageResponse<TaskResponse>` |
| `GET /tasks/{taskId}` | | 200 |
| `PATCH /tasks/{taskId}` | `{version, title?, description?, status?, priority?, assigneeId?, dueDate?, clearAssignee?, clearDueDate?}` | 200 |
| `DELETE /tasks/{taskId}` | | 204 |

`TaskResponse`: `id, projectId, title, description, status, priority, creator{id,username}, assignee{id,username}|null,
dueDate, version, createdAt, updatedAt`.

**Enums:** status `TODO | IN_PROGRESS | BLOCKED | COMPLETED`; priority `LOW | MEDIUM | HIGH | CRITICAL` (upper case).

**List query parameters** (all optional): `status`, `priority`, `assigneeId`, `dueFrom`, `dueTo` (inclusive dates;
tasks without a due date never match a due-date filter), `page` (default 0), `size` (default 20, max 100),
`sort` (`field,asc|desc`, default `createdAt,desc`; fields: `createdAt`, `updatedAt`, `dueDate`, `title`).
`PageResponse`: `content, page, size, totalElements, totalPages`.

**Updating a task (optimistic locking):** send the `version` you last read. If someone changed the task since, the
response is `409`; reload the task and retry. A successful update returns the incremented version. A null field means
"no change"; to remove the assignee or due date send `clearAssignee: true` or `clearDueDate: true`.

## Comments

| Method and path | Body | Success | Notes |
|---|---|---|---|
| `POST /tasks/{taskId}/comments` | `{body}` | 201 `CommentResponse` | Any project member, including VIEWER. Non-members: 404 |
| `GET /tasks/{taskId}/comments?page&size` | | 200 `PageResponse<CommentResponse>` | Oldest first |

`CommentResponse`: `id, taskId, author{id,username}, body, createdAt`. The body is trimmed, must not be blank and is at most 5000
characters. Comments cannot be edited or deleted in this phase (they disappear when their task is deleted).

## Activity history

`GET /tasks/{taskId}/activity?page&size` returns the task's history, newest first, for any project member (non-members: 404).

`ActivityResponse`: `id, taskId, projectId, actor{id,username}, action, details, createdAt`.

| `action` | Recorded when | `details` |
|---|---|---|
| `TASK_CREATED` | A task is created | The task title |
| `TASK_ASSIGNED` | The assignee is set, changed or removed | `Assigned to <username>` or `Unassigned` |
| `STATUS_CHANGED` | The status really changes | `TODO -> IN_PROGRESS` |
| `PRIORITY_CHANGED` | The priority really changes | `MEDIUM -> HIGH` |
| `COMMENT_ADDED` | A comment is added | The first 100 characters of the comment |

Only real changes are recorded: sending the current value again writes nothing. The entry is saved in the same database
transaction as the change, so history and data can never disagree. Deleting a task deletes its history.

## Notifications

All three endpoints only ever show the caller's own notifications.

| Method and path | Success | Notes |
|---|---|---|
| `GET /notifications?unreadOnly=false&page&size` | 200 `PageResponse<NotificationResponse>` | Newest first; `unreadOnly=true` hides read ones |
| `PATCH /notifications/{notificationId}/read` | 200 `NotificationResponse` | Marking twice is fine and keeps the first read time. Someone else's notification: 404 |
| `GET /notifications/unread-count` | 200 `{"unreadCount": 3}` | |

`NotificationResponse`: `id, taskId (null if the task was deleted), type, message, read, readAt, createdAt`.

Who is notified:

| Event | `type` | Recipients |
|---|---|---|
| A task is assigned (on create or update) | `TASK_ASSIGNED` | The new assignee |
| A task's status changes | `TASK_STATUS_CHANGED` | The task's assignee and creator |
| A comment is added | `COMMENT_ADDED` | The task's assignee and creator |

You are never notified about your own actions, and a person who has left the project no longer receives its notifications.
Priority changes do not create notifications.

Notifications are created in the background, **after** the transaction that caused them has committed (design and limits in
`docs/ASYNC_PROCESSING.md`). The response does not wait for them, so a notification normally appears within milliseconds but
not necessarily before the response arrives. Background work is held in memory: if the application crashes or restarts at the
wrong moment, or the work queue is full, that notification is lost (and logged). History and task data are never affected;
the activity entry is always saved together with the change.

## Tracing requests

Every response carries an `X-Correlation-Id` header. You may send your own on a request (1 to 64 characters: letters, digits,
`.`, `_`, `-`; anything else is replaced by a generated id). The id appears in every log line of that request, including the
background notification work it triggers, so one request can be followed through the logs.

## Errors

Every error has the same shape:

```json
{
  "timestamp": "2026-10-20T10:15:30Z",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "path": "/api/v1/projects",
  "fieldErrors": [ { "field": "name", "message": "must not be blank" } ]
}
```

`fieldErrors` appears only for validation errors.

| Status | Meaning |
|---|---|
| 400 | Invalid body, parameter or business rule (bad enum value, unknown sort field, bad assignee, ...) |
| 401 | Missing, invalid, expired or revoked token; wrong login credentials. The message is deliberately generic |
| 403 | Authenticated, but not allowed (project role too low, or not a global ADMIN) |
| 404 | Not found, or not a member of that project |
| 405 | The path exists but not for that HTTP method |
| 415 | The body is not JSON (wrong `Content-Type`) |
| 409 | Stale task version, duplicate member/email/username, or data conflict |
| 500 | Unexpected error (details are logged, never returned) |
