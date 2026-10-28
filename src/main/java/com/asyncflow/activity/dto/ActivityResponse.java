package com.asyncflow.activity.dto;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.entity.TaskActivity;
import com.asyncflow.user.dto.UserSummary;
import java.time.Instant;

public record ActivityResponse(
        Long id,
        Long taskId,
        Long projectId,
        UserSummary actor,
        ActivityAction action,
        String details,
        Instant createdAt) {

    public static ActivityResponse from(TaskActivity activity) {
        Long taskId = activity.getTask() == null ? null : activity.getTask().getId();
        return new ActivityResponse(activity.getId(), taskId, activity.getProject().getId(),
                UserSummary.from(activity.getActor()), activity.getAction(), activity.getDetails(),
                activity.getCreatedAt());
    }
}
