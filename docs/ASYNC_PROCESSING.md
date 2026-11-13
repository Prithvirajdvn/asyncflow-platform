# Asynchronous notification processing (Milestone 6)

This explains how notifications are created in the background, what that does and does not guarantee, and how it is tested.

## The flow

1. A request changes a task (assigns it, changes its status) or adds a comment. The service saves the change **and its
   activity-history row** in one PostgreSQL transaction.
2. Inside that same transaction the service calls `NotificationService`, which publishes a `TaskNotificationEvent`
   (plain ids and text, no JPA entities).
3. The transaction **commits**. Only now does Spring call `NotificationEventListener` (`@TransactionalEventListener`,
   phase `AFTER_COMMIT`). If the transaction rolls back, the listener is never called, so no notification can exist for a
   change that was not saved.
4. The listener is `@Async("notificationExecutor")`: Spring hands it to a small, bounded thread pool and returns
   immediately. The HTTP response is sent without waiting for notification work.
5. On a pool thread, `NotificationCreator.createFor(event)` opens its own short transaction, works out the recipients
   (never the actor; only current project members; assignment notifies only the new assignee) and saves the rows.
6. The listener logs the result with the task id and the request's correlation id. It never throws: an exception is
   logged as an error, because the response has long been sent.

Activity history is deliberately **not** asynchronous: it is part of the business change and is written in the same
transaction (`ActivityService.record` is `MANDATORY` for that reason).

## What `@Async` does not give you

`@Async` is in-memory background execution. It is **not** durable messaging.

| Situation | What happens to the notification |
|---|---|
| The application crashes or is killed after the commit but before the pool ran the work | Lost. Nothing remembers it |
| The application is restarted while work is queued | A normal shutdown waits up to `await-termination-seconds` for queued work; after that, or after a crash, it is lost |
| The pool and queue are full (`on-saturation: DROP`) | Dropped, with a warning and a counter. Not retried |
| An exception while creating the rows (for example the database is briefly unavailable) | Logged as an error with the task id. Not retried |
| The task or a user was deleted before the background step ran | Skipped or logged; nothing is created |

Also: there is no ordering guarantee between notifications of different requests, and a notification may appear a few
milliseconds **after** the response that caused it (eventual consistency). The business data and the history are never affected.

These limits are acceptable for in-app notifications in this phase and are exactly what the later phase fixes
(see "Path to durable delivery").

## Why the listener lives in its own bean (self-invocation)

Spring applies `@Async` (and `@Transactional`) through a proxy around the bean. A call from one method of a class to another
method of the **same** class bypasses the proxy, so it would run synchronously on the caller's thread. Here the call chain
crosses beans: `NotificationService` publishes an event, Spring's event machinery calls the listener bean through its
proxy, and the listener calls `NotificationCreator`, another bean, so both `@Async` and `@Transactional` really apply.

## Transaction boundaries

| Where | Transaction |
|---|---|
| `TaskService` / `CommentService` | One transaction: business change + history + event registration |
| `NotificationService.taskAssigned / statusChanged / commentAdded` | `MANDATORY`: they must run inside that transaction (calling them without one is an error, so an event cannot be silently lost) |
| `NotificationEventListener.onTaskEvent` | Runs after commit on a pool thread; no transaction of its own |
| `NotificationCreator.createFor` | `@Transactional`: a new short transaction on the pool thread |

`@TransactionalEventListener` ignores events published outside a transaction (`fallbackExecution` is false). That is what we want:
no commit, no notification.

## The thread pool

One dedicated `ThreadPoolTaskExecutor` named `notificationExecutor`, thread names `notif-N`. It is **bounded**: a fixed maximum
number of threads and a fixed-size queue. There is no thread per request and no unlimited queue.

| Setting (`app.async.notification.*`) | Default | Meaning |
|---|---|---|
| `core-pool-size` | 2 | Threads kept for notification work |
| `max-pool-size` | 4 | Upper limit; must be at least the core size |
| `queue-capacity` | 100 | Work waiting for a free thread |
| `on-saturation` | `DROP` | `DROP`: log, count, discard (the request is never slowed). `CALLER_RUNS`: log, count, run it on the request thread (nothing lost, that request waits) |
| `await-termination-seconds` | 10 | How long a normal shutdown waits for queued work |

How a thread pool uses them: new work goes to a free core thread; if all core threads are busy it waits in the queue; **only when the
queue is full** are extra threads (up to the maximum) started; when that is not enough either, the work is rejected. So with the
defaults the pool normally stays at 2 threads and up to 100 queued items.

Every rejection is logged at WARN (`Notification executor is saturated ...`) and counted (`NotificationRejectionHandler.rejectedCount()`).

## Tracing a request through both threads

`CorrelationIdFilter` gives every request a correlation id: the client's `X-Correlation-Id` header if it is 1 to 64 characters of
letters, digits, `.`, `_` or `-`, otherwise a fresh UUID. It is returned in the response header and put in the logging context (MDC).
`MdcTaskDecorator` copies the logging context to the pool thread, so the background log line carries the same id, plus the task id:

```
 INFO [cid=3f2c...,task=42] c.a.n.event.NotificationEventListener : Created 1 TASK_ASSIGNED notification(s) for task 42
```

## How it is tested

| Test | Proves |
|---|---|
| `AsyncNotificationTest.theResponseDoesNotWaitForBackgroundProcessing` | With every pool thread busy the API still answers 201 at once, no notification exists yet, and it appears after the threads are freed |
| `AsyncNotificationTest.aRolledBackTransactionCreatesNoNotificationButACommittedOneDoes` | No commit, no notification; commit, notification |
| `AsyncNotificationTest.theCorrelationIdReachesTheBackgroundThread` | The log line is written on a `notif-` thread with the request's correlation id and the task id |
| `AsyncNotificationTest.notificationsFollowTheRecipientRulesAndStayPrivate` | The full recipient rules, mark-as-read and unread counts, now asynchronously |
| `AsyncSaturationTest` | A full pool does not break the request; the rejection is counted; the work is dropped |
| `AsyncConfigTest` | Pool bounds, thread names, drop and caller-runs behaviour, logging context copied |
| `NotificationEventListenerTest` | Failures are logged with the task id and never rethrown |
| `NotificationCreatorTest`, `NotificationServiceTest`, `CorrelationIdFilterTest` | Recipient rules, event contents, correlation id rules |

Because notifications appear only after a commit, the tests that look for them really commit and delete their own data
(`CommittingApiTestSupport`); the other API tests roll back and never see notifications.

## Path to durable delivery (your later phase)

The event already has the right shape for a message: immutable, plain ids and text. To make delivery durable:
1. **Transactional outbox:** instead of publishing in memory, insert the event as a row in an `outbox` table in the *same* transaction
   as the business change (so "changed" and "to be notified" are saved or lost together).
2. **Relay:** a small publisher reads unsent outbox rows and sends them to RabbitMQ, marking them sent only after the broker confirms.
3. **Consumer:** a RabbitMQ listener creates the notifications, with retries and a dead-letter queue for messages that keep failing.
   Delivery becomes at-least-once, so the consumer must be **idempotent** (for example a unique key per event id and recipient).
4. `NotificationCreator.createFor` can stay as it is; only how the event reaches it changes.
