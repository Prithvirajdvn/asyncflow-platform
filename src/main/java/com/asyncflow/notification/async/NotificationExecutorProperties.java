package com.asyncflow.notification.async;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Settings under "app.async.notification" for the background thread pool.
 *
 * How a ThreadPoolExecutor uses them: new work goes to a free core thread; when all core threads are busy it
 * waits in the queue; only when the queue is FULL are extra threads (up to maxPoolSize) started; when even that
 * is not enough the work is rejected and onSaturation decides what happens.
 */
@ConfigurationProperties(prefix = "app.async.notification")
@Validated
public record NotificationExecutorProperties(
        @DefaultValue("2") @Min(1) int corePoolSize,
        @DefaultValue("4") @Min(1) int maxPoolSize,
        @DefaultValue("100") @Min(0) int queueCapacity,
        @DefaultValue("DROP") SaturationPolicy onSaturation,
        @DefaultValue("10") @Min(0) int awaitTerminationSeconds) {

    /** What to do with new work when the pool and its queue are completely full. */
    public enum SaturationPolicy {
        /** Log a warning, count it and discard the work. The request is never slowed down. The work is not retried. */
        DROP,
        /** Log a warning, count it and run the work on the calling (request) thread. Nothing is lost, but that request waits. */
        CALLER_RUNS
    }

    public NotificationExecutorProperties {
        if (maxPoolSize < corePoolSize) {
            throw new IllegalArgumentException("app.async.notification.max-pool-size must be at least core-pool-size");
        }
    }
}
