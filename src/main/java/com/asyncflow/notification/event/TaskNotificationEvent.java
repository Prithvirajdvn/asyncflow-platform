package com.asyncflow.notification.event;

import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.user.entity.User;

/**
 * "Something happened to a task that may need notifications." It only holds plain ids and text, never JPA
 * entities, because it is handed to another thread after the transaction has ended (entities could no longer
 * load their lazy fields there).
 *
 * @param assigneeId the task's assignee at the time of the event (the NEW assignee for TASK_ASSIGNED)
 * @param fromStatus only for TASK_STATUS_CHANGED
 * @param toStatus   only for TASK_STATUS_CHANGED
 */
public record TaskNotificationEvent(
        NotificationType type,
        Long taskId,
        String taskTitle,
        Long projectId,
        Long actorId,
        String actorUsername,
        Long assigneeId,
        Long creatorId,
        TaskStatus fromStatus,
        TaskStatus toStatus) {

    /** Must be called inside the transaction (it reads fields of the entities). */
    public static TaskNotificationEvent of(NotificationType type, Task task, User actor, User assignee,
                                           TaskStatus from, TaskStatus to) {
        return new TaskNotificationEvent(type, task.getId(), task.getTitle(), task.getProject().getId(),
                actor.getId(), actor.getUsername(), idOf(assignee), idOf(task.getCreator()), from, to);
    }

    private static Long idOf(User user) {
        return user == null ? null : user.getId();
    }
}
