package com.asyncflow.notification.service;

import com.asyncflow.common.text.Texts;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.repository.UserRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Turns a TaskNotificationEvent into notification rows. It runs on a background thread after the original
 * transaction has committed, so it opens its own short transaction.
 *
 * Rules: you are never notified about your own actions; an assignment notifies only the new assignee; status
 * changes and comments notify the task's assignee and creator, but only while they are still project members.
 */
@Service
public class NotificationCreator {

    private static final int MAX_MESSAGE = 500;

    private final NotificationRepository notifications;
    private final ProjectMemberRepository members;
    private final UserRepository users;
    private final TaskRepository tasks;

    public NotificationCreator(NotificationRepository notifications, ProjectMemberRepository members,
                               UserRepository users, TaskRepository tasks) {
        this.notifications = notifications;
        this.members = members;
        this.users = users;
        this.tasks = tasks;
    }

    /** @return how many notifications were created */
    @Transactional
    public int createFor(TaskNotificationEvent event) {
        if (!tasks.existsById(event.taskId())) {
            return 0; // the task was deleted before this background step ran
        }
        String message = Texts.truncate(message(event), MAX_MESSAGE);
        int created = 0;
        for (Long recipientId : recipientIds(event)) {
            notifications.save(new Notification(users.getReferenceById(recipientId),
                    tasks.getReferenceById(event.taskId()), event.type(), message));
            created++;
        }
        return created;
    }

    private List<Long> recipientIds(TaskNotificationEvent event) {
        List<Long> candidates = event.type() == NotificationType.TASK_ASSIGNED
                ? Collections.singletonList(event.assigneeId())
                : Arrays.asList(event.assigneeId(), event.creatorId());
        List<Long> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        seen.add(event.actorId()); // never notify the person who did it
        for (Long candidate : candidates) {
            if (candidate == null || !seen.add(candidate)) {
                continue;
            }
            if (members.existsByProjectIdAndUserId(event.projectId(), candidate)) {
                result.add(candidate);
            }
        }
        return result;
    }

    private static String message(TaskNotificationEvent event) {
        return switch (event.type()) {
            case TASK_ASSIGNED -> event.actorUsername() + " assigned you to \"" + event.taskTitle() + "\"";
            case TASK_STATUS_CHANGED -> event.actorUsername() + " changed \"" + event.taskTitle()
                    + "\" from " + event.fromStatus() + " to " + event.toStatus();
            case COMMENT_ADDED -> event.actorUsername() + " commented on \"" + event.taskTitle() + "\"";
        };
    }
}
