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
    @Query("select pm from ProjectMember pm join fetch pm.project p where pm.user.id = :userId order by p.createdAt desc")
    List<ProjectMember> findAllWithProjectByUserId(@Param("userId") Long userId);

    /** Loads each member's user in the same query to avoid N+1 when listing a project's members. */
    @Query("select pm from ProjectMember pm join fetch pm.user where pm.project.id = :projectId order by pm.joinedAt")
    List<ProjectMember> findAllWithUserByProjectId(@Param("projectId") Long projectId);
}
