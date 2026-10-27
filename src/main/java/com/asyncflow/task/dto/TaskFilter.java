package com.asyncflow.task.dto;

import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import java.time.LocalDate;

/** Optional filters for listing tasks; null means "don't filter on this". dueFrom/dueTo are inclusive. */
public record TaskFilter(
        TaskStatus status,
        TaskPriority priority,
        Long assigneeId,
        LocalDate dueFrom,
        LocalDate dueTo) { }
