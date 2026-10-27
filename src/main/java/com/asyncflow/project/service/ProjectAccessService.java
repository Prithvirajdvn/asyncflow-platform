package com.asyncflow.project.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import org.springframework.stereotype.Service;

/**
 * The single place that answers "may this user touch this project?".
 * Non-members get 404 (not 403) so the existence of other people's projects is not revealed.
 */
@Service
public class ProjectAccessService {

    private final ProjectMemberRepository members;

    public ProjectAccessService(ProjectMemberRepository members) {
        this.members = members;
    }

    public ProjectMember requireMembership(Long projectId, Long userId) {
        return requireMembership(projectId, userId, "Project not found");
    }

    public ProjectMember requireMembership(Long projectId, Long userId, String notFoundMessage) {
        return members.findByProjectIdAndUserId(projectId, userId)
                .orElseThrow(() -> ApiException.notFound(notFoundMessage));
    }

    public ProjectMember requireRole(Long projectId, Long userId, ProjectRole... allowed) {
        return checkRole(requireMembership(projectId, userId), allowed);
    }

    /** Verifies an already-loaded membership has one of the allowed roles (403 otherwise). */
    public ProjectMember checkRole(ProjectMember member, ProjectRole... allowed) {
        for (ProjectRole role : allowed) {
            if (member.getRole() == role) {
                return member;
            }
        }
        throw ApiException.forbidden("Your project role (" + member.getRole() + ") does not allow this action");
    }
}
