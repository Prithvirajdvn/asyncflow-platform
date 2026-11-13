package com.asyncflow.notification.async;

import com.asyncflow.notification.async.NotificationExecutorProperties.SaturationPolicy;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Decides what happens when the notification pool and its queue are full: always log and count, then drop or run on the caller. */
public class NotificationRejectionHandler implements RejectedExecutionHandler {

    private static final Logger log = LoggerFactory.getLogger(NotificationRejectionHandler.class);

    private final SaturationPolicy policy;
    private final AtomicLong rejected = new AtomicLong();

    public NotificationRejectionHandler(SaturationPolicy policy) {
        this.policy = policy;
    }

    @Override
    public void rejectedExecution(Runnable task, ThreadPoolExecutor executor) {
        long total = rejected.incrementAndGet();
        log.warn("Notification executor is saturated (active threads={}, queued={}, rejected so far={}); {}",
                executor.getActiveCount(), executor.getQueue().size(), total,
                policy == SaturationPolicy.DROP
                        ? "DROPPING this notification work (it is not retried)"
                        : "running it on the calling thread");
        if (policy == SaturationPolicy.CALLER_RUNS && !executor.isShutdown()) {
            task.run();
        }
    }

    /** How many tasks have been rejected since startup. */
    public long rejectedCount() {
        return rejected.get();
    }
}
