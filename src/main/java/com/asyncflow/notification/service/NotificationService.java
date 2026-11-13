package com.asyncflow.notification.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.notification.dto.NotificationResponse;
import com.asyncflow.notification.dto.UnreadCountResponse;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.user.entity.User;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reading side: lists a user's notifications, marks them read, counts unread ones.
 * Writing side: the taskAssigned / statusChanged / commentAdded methods do NOT create notifications themselves.
 * They publish a TaskNotificationEvent inside the caller's transaction; NotificationEventListener creates the rows
 * in the background once that transaction has committed (see docs/ASYNC_PROCESSING.md).
 */
@Service
public class NotificationService {

    private final NotificationRepository notifications;
    private final ApplicationEventPublisher events;

    public NotificationService(NotificationRepository notifications, ApplicationEventPublisher events) {
        this.notifications = notifications;
        this.events = events;
    }

    // ---------- publishing events (MANDATORY: must be part of the business transaction) ----------

    @Transactional(propagation = Propagation.MANDATORY)
    public void taskAssigned(Task task, User actor, User assignee) {
        events.publishEvent(TaskNotificationEvent.of(NotificationType.TASK_ASSIGNED, task, actor, assignee, null, null));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void statusChanged(Task task, User actor, TaskStatus from, TaskStatus to) {
        events.publishEvent(TaskNotificationEvent.of(NotificationType.TASK_STATUS_CHANGED, task, actor,
                task.getAssignee(), from, to));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void commentAdded(Task task, User actor) {
        events.publishEvent(TaskNotificationEvent.of(NotificationType.COMMENT_ADDED, task, actor,
                task.getAssignee(), null, null));
    }

    // ---------- reading notifications (always only the caller's own) ----------

    @Transactional(readOnly = true)
    public PageResponse<NotificationResponse> list(Long userId, boolean unreadOnly, Pageable pageable) {
        Page<Notification> page = unreadOnly
                ? notifications.findByRecipientIdAndReadAtIsNull(userId, pageable)
                : notifications.findByRecipientId(userId, pageable);
        return PageResponse.from(page.map(NotificationResponse::from));
    }

    /** Someone else's notification is reported as 404, exactly like one that does not exist. */
    @Transactional
    public NotificationResponse markRead(Long userId, Long notificationId) {
        Notification notification = notifications.findById(notificationId)
                .filter(n -> n.getRecipient().getId().equals(userId))
                .orElseThrow(() -> ApiException.notFound("Notification not found"));
        notification.markRead(Instant.now()); // a second call keeps the first read time
        return NotificationResponse.from(notification);
    }

    @Transactional(readOnly = true)
    public UnreadCountResponse unreadCount(Long userId) {
        return new UnreadCountResponse(notifications.countByRecipientIdAndReadAtIsNull(userId));
    }
}
