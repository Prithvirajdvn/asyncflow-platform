package com.asyncflow.activity.repository;

import com.asyncflow.activity.entity.TaskActivity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskActivityRepository extends JpaRepository<TaskActivity, Long> {

    /** One page of a task's history; the entity graph loads each actor in the same query (no N+1). */
    @EntityGraph(attributePaths = "actor")
    Page<TaskActivity> findByTaskId(Long taskId, Pageable pageable);
}
