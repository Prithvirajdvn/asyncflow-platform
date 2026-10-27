package com.asyncflow.task.repository;

import com.asyncflow.task.entity.Task;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    Page<Task> findByProjectId(Long projectId, Pageable pageable);

    /** Filtered, paged search; the entity graph loads creator and assignee in the same query (no N+1). */
    @Override
    @EntityGraph(attributePaths = {"creator", "assignee"})
    Page<Task> findAll(Specification<Task> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"creator", "assignee"})
    Optional<Task> findWithDetailsById(Long id);

    /** Clears the assignee on a project's tasks that were assigned to a user who left the project. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Task t set t.assignee = null, t.updatedAt = :ts "
            + "where t.project.id = :projectId and t.assignee.id = :userId")
    int unassignInProject(@Param("projectId") Long projectId, @Param("userId") Long userId, @Param("ts") Instant ts);
}
