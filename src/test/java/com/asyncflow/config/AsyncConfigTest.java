package com.asyncflow.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asyncflow.notification.async.NotificationExecutorProperties;
import com.asyncflow.notification.async.NotificationExecutorProperties.SaturationPolicy;
import com.asyncflow.notification.async.NotificationRejectionHandler;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Tests the thread pool itself, with small pools so saturation can be forced reliably. */
class AsyncConfigTest {

    private final AsyncConfig config = new AsyncConfig();
    private final CountDownLatch release = new CountDownLatch(1);

    private ThreadPoolTaskExecutor executor;
    private NotificationRejectionHandler handler;

    @AfterEach
    void shutDown() {
        release.countDown(); // let any blocked task finish
        if (executor != null) {
            executor.shutdown();
        }
        MDC.clear();
    }

    @Test
    void theExecutorIsBoundedAsConfigured() {
        start(2, 4, 100, SaturationPolicy.DROP);

        assertThat(executor.getCorePoolSize()).isEqualTo(2);
        assertThat(executor.getMaxPoolSize()).isEqualTo(4);
        assertThat(executor.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(100);
    }

    @Test
    void workRunsOnNamedPoolThreadsNotOnTheCaller() throws Exception {
        start(2, 4, 100, SaturationPolicy.DROP);
        CompletableFuture<String> threadName = new CompletableFuture<>();

        executor.execute(() -> threadName.complete(Thread.currentThread().getName()));

        assertThat(threadName.get(2, TimeUnit.SECONDS)).startsWith("notif-")
                .isNotEqualTo(Thread.currentThread().getName());
    }

    @Test
    void whenSaturatedTheDropPolicyDiscardsTheWorkCountsItAndDoesNotThrow() throws Exception {
        start(1, 1, 0, SaturationPolicy.DROP);
        blockTheOnlyThread();
        AtomicBoolean ran = new AtomicBoolean(false);

        assertThatCode(() -> executor.execute(() -> ran.set(true))).doesNotThrowAnyException();

        assertThat(handler.rejectedCount()).isEqualTo(1);
        assertThat(ran).isFalse();
    }

    @Test
    void whenSaturatedTheCallerRunsPolicyRunsTheWorkOnTheCallingThread() throws Exception {
        start(1, 1, 0, SaturationPolicy.CALLER_RUNS);
        blockTheOnlyThread();
        CompletableFuture<String> threadName = new CompletableFuture<>();

        executor.execute(() -> threadName.complete(Thread.currentThread().getName()));

        assertThat(threadName.get(1, TimeUnit.SECONDS)).isEqualTo(Thread.currentThread().getName());
        assertThat(handler.rejectedCount()).isEqualTo(1);
    }

    @Test
    void theLoggingContextIsCopiedToTheBackgroundThread() throws Exception {
        start(2, 4, 100, SaturationPolicy.DROP);
        MDC.put("correlationId", "c-1");
        CompletableFuture<String> seen = new CompletableFuture<>();

        executor.execute(() -> seen.complete(MDC.get("correlationId")));

        assertThat(seen.get(2, TimeUnit.SECONDS)).isEqualTo("c-1");
        assertThat(MDC.get("correlationId")).isEqualTo("c-1"); // the caller's own context is untouched
    }

    @Test
    void maxPoolSizeSmallerThanCorePoolSizeIsRejectedAtStartup() {
        assertThatThrownBy(() -> new NotificationExecutorProperties(4, 2, 10, SaturationPolicy.DROP, 1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("max-pool-size");
    }

    // ---- helpers ----

    private void start(int core, int max, int queue, SaturationPolicy policy) {
        NotificationExecutorProperties properties = new NotificationExecutorProperties(core, max, queue, policy, 1);
        handler = config.notificationRejectionHandler(properties);
        executor = config.notificationExecutor(properties, handler);
        executor.initialize();
    }

    /** With 1 thread and no queue, one running task means every further task is rejected. */
    private void blockTheOnlyThread() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        executor.execute(() -> {
            started.countDown();
            try {
                release.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
    }
}
