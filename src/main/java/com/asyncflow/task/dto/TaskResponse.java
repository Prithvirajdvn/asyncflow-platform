package com.asyncflow.task.dto;

import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.user.dto.UserSummary;
import java.time.Instant;
import java.time.LocalDate;

public record TaskResponse(
        Long id,
        Long projectId,
        String title,
        String description,
        TaskStatus status,
        TaskPriority priority,
        UserSummary creator,
        UserSummary assignee,
        LocalDate dueDate,
        Long version,
        Instant createdAt,
        Instant updatedAt) {

    /** Call inside a transaction: creator and assignee are lazy and may be loaded here. */
    public static TaskResponse from(Task task) {
        return new TaskResponse(task.getId(), task.getProject().getId(), task.getTitle(), task.getDescription(),
                task.getStatus(), task.getPriority(), UserSummary.from(task.getCreator()),
                UserSummary.from(task.getAssignee()), task.getDueDate(), task.getVersion(),
                task.getCreatedAt(), task.getUpdatedAt());
    }
}
