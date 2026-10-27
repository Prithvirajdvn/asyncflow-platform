package com.asyncflow.task.dto;

import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * PATCH body. A null field means "no change". To remove the assignee or due date, send
 * clearAssignee / clearDueDate = true. "version" must be the version the client last read.
 */
public record UpdateTaskRequest(
        @NotNull Long version,
        @Size(max = 200) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String title,
        @Size(max = 5000) String description,
        TaskStatus status,
        TaskPriority priority,
        Long assigneeId,
        LocalDate dueDate,
        Boolean clearAssignee,
        Boolean clearDueDate) { }
