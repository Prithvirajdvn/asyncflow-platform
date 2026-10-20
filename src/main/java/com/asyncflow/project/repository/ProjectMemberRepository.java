package com.asyncflow.project.repository;

import com.asyncflow.project.entity.ProjectMember;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, Long> {

    Optional<ProjectMember> findByProjectIdAndUserId(Long projectId, Long userId);

    boolean existsByProjectIdAndUserId(Long projectId, Long userId);

    /** Loads the projects in the same query (join fetch) to avoid N+1 when listing "my projects". */
    @Query("select pm from ProjectMember pm join fetch pm.project where pm.user.id = :userId")
    List<ProjectMember> findAllWithProjectByUserId(@Param("userId") Long userId);
}
