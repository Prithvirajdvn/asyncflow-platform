package com.asyncflow.notification.dto;

import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import java.time.Instant;

/** taskId is null if the task was deleted after the notification was created. */
public record NotificationResponse(
        Long id,
        Long taskId,
        NotificationType type,
        String message,
        boolean read,
        Instant readAt,
        Instant createdAt) {

    public static NotificationResponse from(Notification notification) {
        Long taskId = notification.getTask() == null ? null : notification.getTask().getId();
        return new NotificationResponse(notification.getId(), taskId, notification.getType(),
                notification.getMessage(), notification.isRead(), notification.getReadAt(),
                notification.getCreatedAt());
    }
}
