package com.asyncflow.config;

import com.asyncflow.common.async.MdcTaskDecorator;
import com.asyncflow.notification.async.NotificationExecutorProperties;
import com.asyncflow.notification.async.NotificationRejectionHandler;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Turns on @Async and defines the one dedicated, BOUNDED thread pool used for notification work.
 * Bounded means: a fixed maximum number of threads and a fixed-size queue, so a burst of requests can never
 * create unlimited threads or unlimited queued work.
 *
 * Important: work waiting in this pool lives only in this JVM's memory. If the application crashes or is
 * killed, that work is lost. @Async is not durable messaging.
 */
@Configuration
@EnableAsync
@EnableConfigurationProperties(NotificationExecutorProperties.class)
public class AsyncConfig {

    public static final String NOTIFICATION_EXECUTOR = "notificationExecutor";

    @Bean
    public NotificationRejectionHandler notificationRejectionHandler(NotificationExecutorProperties properties) {
        return new NotificationRejectionHandler(properties.onSaturation());
    }

    @Bean(name = NOTIFICATION_EXECUTOR)
    public ThreadPoolTaskExecutor notificationExecutor(NotificationExecutorProperties properties,
                                                       NotificationRejectionHandler rejectionHandler) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(properties.corePoolSize());
        executor.setMaxPoolSize(properties.maxPoolSize());
        executor.setQueueCapacity(properties.queueCapacity());
        executor.setThreadNamePrefix("notif-");
        executor.setTaskDecorator(new MdcTaskDecorator());
        executor.setRejectedExecutionHandler(rejectionHandler);
        // On a normal shutdown, let queued work finish (up to a limit). This does not help after a crash.
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(properties.awaitTerminationSeconds());
        return executor;
    }
}
