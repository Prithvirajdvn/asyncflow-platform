package com.asyncflow.notification.event;

import com.asyncflow.config.AsyncConfig;
import com.asyncflow.notification.service.NotificationCreator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Receives task events and creates the notifications in the background.
 *
 * - AFTER_COMMIT: it is only called once the database transaction that published the event has really committed.
 *   If that transaction rolls back, this method is never called.
 * - @Async: the work runs on the bounded "notificationExecutor" pool, so the HTTP response does not wait for it.
 *   Because Spring applies @Async through a proxy, this method must be called from ANOTHER bean (Spring's event
 *   mechanism does that); calling it from a method of this same class would run it synchronously.
 * - It never throws: an exception here has nowhere useful to go (the response was already sent), so it is logged.
 */
@Component
public class NotificationEventListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationEventListener.class);

    private final NotificationCreator creator;

    public NotificationEventListener(NotificationCreator creator) {
        this.creator = creator;
    }

    @Async(AsyncConfig.NOTIFICATION_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onTaskEvent(TaskNotificationEvent event) {
        MDC.put("taskId", String.valueOf(event.taskId()));
        try {
            int created = creator.createFor(event);
            log.info("Created {} {} notification(s) for task {}", created, event.type(), event.taskId());
        } catch (Exception e) {
            log.error("Could not create {} notifications for task {}; they are lost (background work is not retried)",
                    event.type(), event.taskId(), e);
        } finally {
            MDC.remove("taskId");
        }
    }
}
