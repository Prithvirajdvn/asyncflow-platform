package com.asyncflow.task.repository;

import com.asyncflow.task.entity.Task;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskRepository extends JpaRepository<Task, Long> {

    // Filtering by status/priority/assignee/due date is added in Milestone 3.
    Page<Task> findByProjectId(Long projectId, Pageable pageable);
}
