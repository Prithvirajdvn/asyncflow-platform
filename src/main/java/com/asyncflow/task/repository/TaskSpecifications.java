package com.asyncflow.task.repository;

import com.asyncflow.task.dto.TaskFilter;
import com.asyncflow.task.entity.Task;
import java.time.LocalDate;
import org.springframework.data.jpa.domain.Specification;

/** Builds the dynamic WHERE clause for task searches; only filters that were supplied are added. */
public final class TaskSpecifications {

    private TaskSpecifications() { }

    public static Specification<Task> forProject(Long projectId, TaskFilter filter) {
        Specification<Task> spec = (root, query, cb) -> cb.equal(root.get("project").get("id"), projectId);
        if (filter.status() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.status()));
        }
        if (filter.priority() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("priority"), filter.priority()));
        }
        if (filter.assigneeId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("assignee").get("id"), filter.assigneeId()));
        }
        if (filter.dueFrom() != null) {
            spec = spec.and((root, query, cb) ->
                    cb.greaterThanOrEqualTo(root.<LocalDate>get("dueDate"), filter.dueFrom()));
        }
        if (filter.dueTo() != null) {
            spec = spec.and((root, query, cb) ->
                    cb.lessThanOrEqualTo(root.<LocalDate>get("dueDate"), filter.dueTo()));
        }
        return spec;
    }
}
