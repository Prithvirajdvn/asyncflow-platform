package com.asyncflow.project.dto;

import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectRole;
import java.time.Instant;

/** A project as seen by one user; myRole is that user's role in it. */
public record ProjectResponse(
        Long id,
        String name,
        String description,
        Long ownerId,
        ProjectRole myRole,
        Instant createdAt,
        Instant updatedAt) {

    public static ProjectResponse from(Project project, ProjectRole myRole) {
        return new ProjectResponse(project.getId(), project.getName(), project.getDescription(),
                project.getOwner().getId(), myRole, project.getCreatedAt(), project.getUpdatedAt());
    }
}
