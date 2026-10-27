package com.asyncflow.task.controller;

import com.asyncflow.common.web.PageRequests;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.security.CurrentUserProvider;
import com.asyncflow.task.dto.CreateTaskRequest;
import com.asyncflow.task.dto.TaskFilter;
import com.asyncflow.task.dto.TaskResponse;
import com.asyncflow.task.dto.UpdateTaskRequest;
import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.task.service.TaskService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Set;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TaskController {

    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "updatedAt", "dueDate", "title");

    private final TaskService taskService;
    private final CurrentUserProvider currentUser;

    public TaskController(TaskService taskService, CurrentUserProvider currentUser) {
        this.taskService = taskService;
        this.currentUser = currentUser;
    }

    @PostMapping("/projects/{projectId}/tasks")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(@PathVariable Long projectId, @Valid @RequestBody CreateTaskRequest request) {
        return taskService.create(currentUser.currentUserId(), projectId, request);
    }

    @GetMapping("/projects/{projectId}/tasks")
    public PageResponse<TaskResponse> list(
            @PathVariable Long projectId,
            @RequestParam(required = false) TaskStatus status,
            @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dueTo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        TaskFilter filter = new TaskFilter(status, priority, assigneeId, dueFrom, dueTo);
        return taskService.list(currentUser.currentUserId(), projectId, filter,
                PageRequests.of(page, size, sort, SORT_FIELDS));
    }

    @GetMapping("/tasks/{taskId}")
    public TaskResponse get(@PathVariable Long taskId) {
        return taskService.get(currentUser.currentUserId(), taskId);
    }

    @PatchMapping("/tasks/{taskId}")
    public TaskResponse update(@PathVariable Long taskId, @Valid @RequestBody UpdateTaskRequest request) {
        return taskService.update(currentUser.currentUserId(), taskId, request);
    }

    @DeleteMapping("/tasks/{taskId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long taskId) {
        taskService.delete(currentUser.currentUserId(), taskId);
    }
}
