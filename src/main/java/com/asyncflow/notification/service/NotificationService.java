package com.asyncflow.notification.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.common.text.Texts;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.notification.dto.NotificationResponse;
import com.asyncflow.notification.dto.UnreadCountResponse;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.user.entity.User;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * In-app notifications. Rules: you are never notified about your own actions; assignment notifies the
 * new assignee; status changes and comments notify the task's assignee and creator, but only while
 * they are still members of the project.
 *
 * In Milestone 5 the create methods run inside the request's transaction. Milestone 6 moves them to
 * a background step that runs after the transaction commits.
 */
@Service
public class NotificationService {

    private static final int MAX_MESSAGE = 500;

    private final NotificationRepository notifications;
    private final ProjectMemberRepository members;

    public NotificationService(NotificationRepository notifications, ProjectMemberRepository members) {
        this.notifications = notifications;
        this.members = members;
    }

    // ---------- creating notifications ----------

    @Transactional
    public void taskAssigned(Task task, User actor, User assignee) {
        if (assignee.getId().equals(actor.getId())) {
            return;
        }
        save(assignee, task, NotificationType.TASK_ASSIGNED,
                actor.getUsername() + " assigned you to \"" + task.getTitle() + "\"");
    }

    @Transactional
    public void statusChanged(Task task, User actor, TaskStatus from, TaskStatus to) {
        String message = actor.getUsername() + " changed \"" + task.getTitle() + "\" from " + from + " to " + to;
        for (User recipient : recipients(task, actor)) {
            save(recipient, task, NotificationType.TASK_STATUS_CHANGED, message);
        }
    }

    @Transactional
    public void commentAdded(Task task, User actor) {
        String message = actor.getUsername() + " commented on \"" + task.getTitle() + "\"";
        for (User recipient : recipients(task, actor)) {
            save(recipient, task, NotificationType.COMMENT_ADDED, message);
        }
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

    // ---------- helpers ----------

    private List<User> recipients(Task task, User actor) {
        List<User> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        seen.add(actor.getId());
        for (User candidate : Arrays.asList(task.getAssignee(), task.getCreator())) {
            if (candidate == null || !seen.add(candidate.getId())) {
                continue;
            }
            if (members.existsByProjectIdAndUserId(task.getProject().getId(), candidate.getId())) {
                result.add(candidate);
            }
        }
        return result;
    }

    private void save(User recipient, Task task, NotificationType type, String message) {
        notifications.save(new Notification(recipient, task, type, Texts.truncate(message, MAX_MESSAGE)));
    }
}
