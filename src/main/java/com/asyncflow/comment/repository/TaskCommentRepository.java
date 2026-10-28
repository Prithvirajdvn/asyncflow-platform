package com.asyncflow.comment.repository;

import com.asyncflow.comment.entity.TaskComment;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskCommentRepository extends JpaRepository<TaskComment, Long> {

    List<TaskComment> findByTaskIdOrderByCreatedAtAsc(Long taskId);

    /** One page of a task's comments; the entity graph loads each author in the same query (no N+1). */
    @EntityGraph(attributePaths = "author")
    Page<TaskComment> findByTaskId(Long taskId, Pageable pageable);
}
