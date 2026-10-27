package com.asyncflow.task.dto;

import com.asyncflow.task.entity.TaskPriority;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/** New tasks always start as TODO. Priority defaults to MEDIUM when omitted. */
public record CreateTaskRequest(
        @NotBlank @Size(max = 200) String title,
        @Size(max = 5000) String description,
        TaskPriority priority,
        Long assigneeId,
        LocalDate dueDate) { }
