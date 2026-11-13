package com.asyncflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.asyncflow.notification.async.NotificationRejectionHandler;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.ActiveProfiles;

/** A one-thread pool with no queue, so one busy thread makes the pool "full". */
@SpringBootTest(properties = {
        "app.async.notification.core-pool-size=1",
        "app.async.notification.max-pool-size=1",
        "app.async.notification.queue-capacity=0"})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AsyncSaturationTest extends CommittingApiTestSupport {

    @Autowired
    @Qualifier("notificationExecutor")
    private ThreadPoolTaskExecutor executor;
    @Autowired
    private NotificationRejectionHandler rejectionHandler;

    @Test
    void aSaturatedExecutorNeverBreaksTheRequest() throws Exception {
        long projectId = createProject();
        addMember(projectId, member, "MEMBER");
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch started = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            awaitQuietly(release);
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        long rejectedBefore = rejectionHandler.rejectedCount();

        try {
            // The pool is full: the business change must still succeed (createTask expects 201) ...
            createTask(projectId, Map.of("title", "Task", "assigneeId", member.getId()));

            // ... the dropped work is counted and logged, and no notification exists.
            assertThat(rejectionHandler.rejectedCount()).isEqualTo(rejectedBefore + 1);
            assertThat(unreadCount(member)).isZero();
        } finally {
            release.countDown();
        }

        Thread.sleep(300);
        assertThat(unreadCount(member)).isZero(); // dropped work is not retried
    }
}
