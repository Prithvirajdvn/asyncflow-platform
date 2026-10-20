package com.asyncflow.activity.repository;

import com.asyncflow.activity.entity.TaskActivity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskActivityRepository extends JpaRepository<TaskActivity, Long> {

    Page<TaskActivity> findByTaskId(Long taskId, Pageable pageable);
}
