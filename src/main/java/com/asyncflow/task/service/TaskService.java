package com.asyncflow.task.service;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.service.ActivityService;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.notification.service.NotificationService;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.service.ProjectAccessService;
import com.asyncflow.task.dto.CreateTaskRequest;
import com.asyncflow.task.dto.TaskFilter;
import com.asyncflow.task.dto.TaskResponse;
import com.asyncflow.task.dto.UpdateTaskRequest;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.task.repository.TaskSpecifications;
import com.asyncflow.user.entity.User;
import java.util.Objects;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Task rules: every project member can read. OWNER, ADMIN and MEMBER can create and edit.
 * VIEWER is read-only. Delete: OWNER/ADMIN any task, MEMBER only tasks they created.
 * Every real change is written to the activity history in the same transaction, and
 * assignments and status changes create notifications.
 */
@Service
public class TaskService {

    private static final ProjectRole[] WRITERS = {ProjectRole.OWNER, ProjectRole.ADMIN, ProjectRole.MEMBER};
    private static final String TASK_NOT_FOUND = "Task not found";

    private final TaskRepository tasks;
    private final ProjectMemberRepository members;
    private final ProjectAccessService access;
    private final ActivityService activity;
    private final NotificationService notifications;

    public TaskService(TaskRepository tasks, ProjectMemberRepository members, ProjectAccessService access,
                       ActivityService activity, NotificationService notifications) {
        this.tasks = tasks;
        this.members = members;
        this.access = access;
        this.activity = activity;
        this.notifications = notifications;
    }

    @Transactional
    public TaskResponse create(Long userId, Long projectId, CreateTaskRequest request) {
        ProjectMember actor = access.requireRole(projectId, userId, WRITERS);
        User actorUser = actor.getUser();
        Task task = new Task(actor.getProject(), request.title().trim(), actorUser);
        task.setDescription(request.description());
        if (request.priority() != null) {
            task.setPriority(request.priority());
        }
        User assignee = null;
        if (request.assigneeId() != null) {
            assignee = resolveAssignee(projectId, request.assigneeId());
            task.setAssignee(assignee);
        }
        task.setDueDate(request.dueDate());
        tasks.save(task);

        activity.record(task, actorUser, ActivityAction.TASK_CREATED, task.getTitle());
        if (assignee != null) {
            activity.record(task, actorUser, ActivityAction.TASK_ASSIGNED, "Assigned to " + assignee.getUsername());
            notifications.taskAssigned(task, actorUser, assignee);
        }
        return TaskResponse.from(task);
    }

    @Transactional(readOnly = true)
    public PageResponse<TaskResponse> list(Long userId, Long projectId, TaskFilter filter, Pageable pageable) {
        access.requireMembership(projectId, userId);
        if (filter.dueFrom() != null && filter.dueTo() != null && filter.dueFrom().isAfter(filter.dueTo())) {
            throw ApiException.badRequest("dueFrom must not be after dueTo");
        }
        Page<TaskResponse> page = tasks.findAll(TaskSpecifications.forProject(projectId, filter), pageable)
                .map(TaskResponse::from);
        return PageResponse.from(page);
    }

    @Transactional(readOnly = true)
    public TaskResponse get(Long userId, Long taskId) {
        Task task = loadTask(taskId);
        access.requireMembership(task.getProject().getId(), userId, TASK_NOT_FOUND);
        return TaskResponse.from(task);
    }

    @Transactional
    public TaskResponse update(Long userId, Long taskId, UpdateTaskRequest request) {
        Task task = loadTask(taskId);
        Long projectId = task.getProject().getId();
        ProjectMember actor = access.requireMembership(projectId, userId, TASK_NOT_FOUND);
        access.checkRole(actor, WRITERS);

        if (!request.version().equals(task.getVersion())) {
            throw ApiException.conflict("Task was modified by someone else (current version "
                    + task.getVersion() + "); reload it and try again");
        }
        boolean clearAssignee = Boolean.TRUE.equals(request.clearAssignee());
        boolean clearDueDate = Boolean.TRUE.equals(request.clearDueDate());
        if (clearAssignee && request.assigneeId() != null) {
            throw ApiException.badRequest("Send either assigneeId or clearAssignee, not both");
        }
        if (clearDueDate && request.dueDate() != null) {
            throw ApiException.badRequest("Send either dueDate or clearDueDate, not both");
        }
        boolean anyChange = request.title() != null || request.description() != null
                || request.status() != null || request.priority() != null
                || request.assigneeId() != null || request.dueDate() != null
                || clearAssignee || clearDueDate;
        if (!anyChange) {
            throw ApiException.badRequest("No fields to update");
        }

        // Remember the old values so only real changes are written to the history.
        TaskStatus oldStatus = task.getStatus();
        TaskPriority oldPriority = task.getPriority();
        Long oldAssigneeId = idOf(task.getAssignee());

        if (request.title() != null) {
            task.setTitle(request.title().trim());
        }
        if (request.description() != null) {
            task.setDescription(request.description());
        }
        if (request.status() != null) {
            task.setStatus(request.status());
        }
        if (request.priority() != null) {
            task.setPriority(request.priority());
        }
        if (clearAssignee) {
            task.setAssignee(null);
        } else if (request.assigneeId() != null) {
            task.setAssignee(resolveAssignee(projectId, request.assigneeId()));
        }
        if (clearDueDate) {
            task.setDueDate(null);
        } else if (request.dueDate() != null) {
            task.setDueDate(request.dueDate());
        }
        tasks.saveAndFlush(task); // flush now so the response carries the new version and updatedAt

        recordChanges(task, actor.getUser(), oldStatus, oldPriority, oldAssigneeId);
        return TaskResponse.from(task);
    }

    @Transactional
    public void delete(Long userId, Long taskId) {
        Task task = loadTask(taskId);
        ProjectMember actor = access.requireMembership(task.getProject().getId(), userId, TASK_NOT_FOUND);
        boolean manager = actor.getRole() == ProjectRole.OWNER || actor.getRole() == ProjectRole.ADMIN;
        boolean creatorMember = actor.getRole() == ProjectRole.MEMBER && task.getCreator().getId().equals(userId);
        if (!manager && !creatorMember) {
            throw ApiException.forbidden("Only project owners/admins or the task's creator can delete this task");
        }
        tasks.delete(task); // the database also deletes its comments and history; notifications are kept
    }

    private void recordChanges(Task task, User actor, TaskStatus oldStatus, TaskPriority oldPriority, Long oldAssigneeId) {
        if (task.getStatus() != oldStatus) {
            activity.record(task, actor, ActivityAction.STATUS_CHANGED, oldStatus + " -> " + task.getStatus());
            notifications.statusChanged(task, actor, oldStatus, task.getStatus());
        }
        if (task.getPriority() != oldPriority) {
            activity.record(task, actor, ActivityAction.PRIORITY_CHANGED, oldPriority + " -> " + task.getPriority());
        }
        User assignee = task.getAssignee();
        if (!Objects.equals(oldAssigneeId, idOf(assignee))) {
            if (assignee == null) {
                activity.record(task, actor, ActivityAction.TASK_ASSIGNED, "Unassigned");
            } else {
                activity.record(task, actor, ActivityAction.TASK_ASSIGNED, "Assigned to " + assignee.getUsername());
                notifications.taskAssigned(task, actor, assignee);
            }
        }
    }

    private static Long idOf(User user) {
        return user == null ? null : user.getId();
    }

    private Task loadTask(Long taskId) {
        return tasks.findWithDetailsById(taskId).orElseThrow(() -> ApiException.notFound(TASK_NOT_FOUND));
    }

    /** The assignee must belong to the project and must not be a read-only VIEWER. */
    private User resolveAssignee(Long projectId, Long assigneeId) {
        ProjectMember candidate = members.findByProjectIdAndUserId(projectId, assigneeId)
                .orElseThrow(() -> ApiException.badRequest("Assignee must be a member of the project"));
        if (candidate.getRole() == ProjectRole.VIEWER) {
            throw ApiException.badRequest("Viewers cannot be assigned tasks");
        }
        return candidate.getUser();
    }
}
