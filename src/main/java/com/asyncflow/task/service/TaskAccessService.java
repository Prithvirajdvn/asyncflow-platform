package com.asyncflow.task.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.service.ProjectAccessService;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.repository.TaskRepository;
import org.springframework.stereotype.Service;

/** Loads a task for a user who must belong to its project. Non-members get 404 "Task not found". */
@Service
public class TaskAccessService {

    private final TaskRepository tasks;
    private final ProjectAccessService access;

    public TaskAccessService(TaskRepository tasks, ProjectAccessService access) {
        this.tasks = tasks;
        this.access = access;
    }

    public TaskAccess require(Long taskId, Long userId) {
        Task task = tasks.findWithDetailsById(taskId).orElseThrow(() -> ApiException.notFound("Task not found"));
        ProjectMember member = access.requireMembership(task.getProject().getId(), userId, "Task not found");
        return new TaskAccess(task, member);
    }

    /** The task and the caller's membership (which holds their project role and user). */
    public record TaskAccess(Task task, ProjectMember member) { }
}
