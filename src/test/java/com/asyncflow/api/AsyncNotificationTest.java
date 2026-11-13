package com.asyncflow.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.NotificationEventListener;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.testsupport.CapturingAppender;
import com.asyncflow.user.entity.User;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Proves the asynchronous workflow end to end: real commits, the real bounded executor, the real listener.
 * Not @Transactional on purpose (see CommittingApiTestSupport).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AsyncNotificationTest extends CommittingApiTestSupport {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    @Qualifier("notificationExecutor")
    private ThreadPoolTaskExecutor executor;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private ApplicationEventPublisher publisher;

    @Test
    void theResponseDoesNotWaitForBackgroundProcessing() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        CountDownLatch release = new CountDownLatch(1);
        occupyAllWorkerThreads(release);
        try {
            // Both pool threads are busy, so the notification work can only wait in the queue.
            createTask(projectId, Map.of("title", "Task", "assigneeId", member.getId())); // still returns 201 at once

            assertThat(unreadCount(member)).isZero();
            assertThat(executor.getThreadPoolExecutor().getQueue().size()).isGreaterThanOrEqualTo(1);
        } finally {
            release.countDown();
        }

        await().atMost(WAIT).untilAsserted(() -> assertThat(unreadCount(member)).isEqualTo(1));
    }

    @Test
    void aRolledBackTransactionCreatesNoNotificationButACommittedOneDoes() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        long taskId = createTask(projectId, Map.of("title", "Task"));
        TaskNotificationEvent event = new TaskNotificationEvent(NotificationType.COMMENT_ADDED, taskId, "Task", projectId,
                owner.getId(), owner.getUsername(), member.getId(), owner.getId(), null, null);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);

        transaction.executeWithoutResult(status -> {
            publisher.publishEvent(event);
            status.setRollbackOnly();
        });
        Thread.sleep(500); // a negative check needs some waiting: give a (wrongly) triggered background step time to run
        assertThat(unreadCount(member)).isZero();

        transaction.executeWithoutResult(status -> publisher.publishEvent(event));
        await().atMost(WAIT).untilAsserted(() -> assertThat(unreadCount(member)).isEqualTo(1));
    }

    @Test
    void theCorrelationIdReachesTheBackgroundThread() throws Exception {
        String correlationId = "cid-test-1234";
        CapturingAppender logs = CapturingAppender.attachTo(NotificationEventListener.class);
        try {
            long projectId = createProject();
            addMember(projectId, member, "MEMBER");

            call(post("/api/v1/projects/" + projectId + "/tasks").header("X-Correlation-Id", correlationId), owner,
                    Map.of("title", "Task", "assigneeId", member.getId()))
                    .andExpect(status().isCreated())
                    .andExpect(header().string("X-Correlation-Id", correlationId));

            await().atMost(WAIT).untilAsserted(() -> assertThat(logs.events()).anySatisfy(e -> {
                assertThat(e.getFormattedMessage()).contains("Created 1 TASK_ASSIGNED");
                assertThat(e.getMDCPropertyMap()).containsEntry("correlationId", correlationId).containsKey("taskId");
                assertThat(e.getThreadName()).startsWith("notif-");
            }));
        } finally {
            logs.detachFrom(NotificationEventListener.class);
        }
    }

    @Test
    void notificationsFollowTheRecipientRulesAndStayPrivate() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        addMember(projectId, viewer, "VIEWER");

        // owner creates a task assigned to member: only member is notified
        long taskId = createTask(projectId, Map.of("title", "Task", "assigneeId", member.getId()));
        awaitUnread(member, 1);
        expectUnread(owner, 0);
        expectUnread(viewer, 0);

        // member completes it: creator (owner) is notified, the actor (member) is not
        call(patch("/api/v1/tasks/" + taskId), member, Map.of("version", 0, "status", "COMPLETED"))
                .andExpect(status().isOk());
        awaitUnread(owner, 1);
        expectUnread(member, 1);

        // viewer comments: assignee (member) and creator (owner) are notified
        call(post("/api/v1/tasks/" + taskId + "/comments"), viewer, Map.of("body", "Nice work"))
                .andExpect(status().isCreated());
        awaitUnread(member, 2);
        awaitUnread(owner, 2);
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

        // someone else cannot touch it; the member can mark their own, repeatedly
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

    // ---------- helpers ----------

    /** Keeps every pool thread busy so newly submitted work has to wait in the queue. */
    private void occupyAllWorkerThreads(CountDownLatch release) throws InterruptedException {
        int threads = executor.getCorePoolSize();
        CountDownLatch started = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            executor.execute(() -> {
                started.countDown();
                awaitQuietly(release);
            });
        }
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    }

    private void awaitUnread(User user, int expected) {
        await().atMost(WAIT).untilAsserted(() -> expectUnread(user, expected));
    }

    private void expectUnread(User user, int expected) throws Exception {
        call(get("/api/v1/notifications/unread-count"), user, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(expected));
    }
}
