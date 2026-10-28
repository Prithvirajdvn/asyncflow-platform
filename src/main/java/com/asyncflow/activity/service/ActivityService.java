package com.asyncflow.activity.service;

import com.asyncflow.activity.dto.ActivityResponse;
import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.entity.TaskActivity;
import com.asyncflow.activity.repository.TaskActivityRepository;
import com.asyncflow.common.text.Texts;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.service.TaskAccessService;
import com.asyncflow.user.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ActivityService {

    private static final int MAX_DETAILS = 500;

    private final TaskActivityRepository activities;
    private final TaskAccessService taskAccess;

    public ActivityService(TaskActivityRepository activities, TaskAccessService taskAccess) {
        this.activities = activities;
        this.taskAccess = taskAccess;
    }

    /**
     * Writes one history entry. MANDATORY: it must run inside the transaction of the change it
     * describes, so history and data are saved together or not at all.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(Task task, User actor, ActivityAction action, String details) {
        activities.save(new TaskActivity(task.getProject(), task, actor, action, Texts.truncate(details, MAX_DETAILS)));
    }

    /** Any member of the task's project may read its history. */
    @Transactional(readOnly = true)
    public PageResponse<ActivityResponse> list(Long userId, Long taskId, Pageable pageable) {
        taskAccess.require(taskId, userId);
        return PageResponse.from(activities.findByTaskId(taskId, pageable).map(ActivityResponse::from));
    }
}
