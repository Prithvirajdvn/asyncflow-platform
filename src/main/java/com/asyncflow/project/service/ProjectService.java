package com.asyncflow.project.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.dto.CreateProjectRequest;
import com.asyncflow.project.dto.ProjectResponse;
import com.asyncflow.project.dto.UpdateProjectRequest;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.repository.ProjectRepository;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private final ProjectRepository projects;
    private final ProjectMemberRepository members;
    private final UserRepository users;
    private final ProjectAccessService access;

    public ProjectService(ProjectRepository projects, ProjectMemberRepository members,
                          UserRepository users, ProjectAccessService access) {
        this.projects = projects;
        this.members = members;
        this.users = users;
        this.access = access;
    }

    /** The creator becomes the project's OWNER member in the same transaction. */
    @Transactional
    public ProjectResponse create(Long userId, CreateProjectRequest request) {
        User owner = users.getReferenceById(userId);
        Project project = projects.save(new Project(request.name().trim(), request.description(), owner));
        members.save(new ProjectMember(project, owner, ProjectRole.OWNER));
        return ProjectResponse.from(project, ProjectRole.OWNER);
    }

    @Transactional(readOnly = true)
    public List<ProjectResponse> listMine(Long userId) {
        return members.findAllWithProjectByUserId(userId).stream()
                .map(m -> ProjectResponse.from(m.getProject(), m.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public ProjectResponse get(Long userId, Long projectId) {
        ProjectMember membership = access.requireMembership(projectId, userId);
        return ProjectResponse.from(membership.getProject(), membership.getRole());
    }

    /** Only the OWNER may edit project details. */
    @Transactional
    public ProjectResponse update(Long userId, Long projectId, UpdateProjectRequest request) {
        ProjectMember membership = access.requireRole(projectId, userId, ProjectRole.OWNER);
        if (request.name() == null && request.description() == null) {
            throw ApiException.badRequest("No fields to update");
        }
        Project project = membership.getProject();
        if (request.name() != null) {
            project.setName(request.name().trim());
        }
        if (request.description() != null) {
            project.setDescription(request.description());
        }
        projects.saveAndFlush(project); // flush now so updatedAt in the response is the new value
        return ProjectResponse.from(project, membership.getRole());
    }

    /**
     * Only the OWNER may delete. The database cascades the delete to members, tasks, comments and
     * activity; notifications are kept with their task reference cleared.
     */
    @Transactional
    public void delete(Long userId, Long projectId) {
        access.requireRole(projectId, userId, ProjectRole.OWNER);
        projects.deleteById(projectId);
        projects.flush(); // run the DELETE (and the database cascades) now, not at some later flush
    }
}
