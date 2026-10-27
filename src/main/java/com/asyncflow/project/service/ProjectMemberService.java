package com.asyncflow.project.service;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.dto.AddMemberRequest;
import com.asyncflow.project.dto.MemberResponse;
import com.asyncflow.project.dto.UpdateMemberRoleRequest;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Member rules: OWNER and ADMIN manage members. The OWNER role is never granted or changed.
 * Only the OWNER may grant or change the ADMIN role, or remove an ADMIN.
 */
@Service
public class ProjectMemberService {

    private final ProjectMemberRepository members;
    private final UserRepository users;
    private final TaskRepository tasks;
    private final ProjectAccessService access;

    public ProjectMemberService(ProjectMemberRepository members, UserRepository users,
                                TaskRepository tasks, ProjectAccessService access) {
        this.members = members;
        this.users = users;
        this.tasks = tasks;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public List<MemberResponse> list(Long userId, Long projectId) {
        access.requireMembership(projectId, userId);
        return members.findAllWithUserByProjectId(projectId).stream().map(MemberResponse::from).toList();
    }

    @Transactional
    public MemberResponse add(Long actorId, Long projectId, AddMemberRequest request) {
        ProjectMember actor = access.requireRole(projectId, actorId, ProjectRole.OWNER, ProjectRole.ADMIN);
        ProjectRole role = request.role();
        if (role == ProjectRole.OWNER) {
            throw ApiException.badRequest("The OWNER role cannot be granted");
        }
        if (role == ProjectRole.ADMIN && actor.getRole() != ProjectRole.OWNER) {
            throw ApiException.forbidden("Only the project owner can grant the ADMIN role");
        }
        User user = users.findByEmail(request.email().trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound("No user with that email"));
        if (members.existsByProjectIdAndUserId(projectId, user.getId())) {
            throw ApiException.conflict("User is already a member of this project");
        }
        ProjectMember saved = members.save(new ProjectMember(actor.getProject(), user, role));
        return MemberResponse.from(saved);
    }

    @Transactional
    public MemberResponse changeRole(Long actorId, Long projectId, Long targetUserId, UpdateMemberRoleRequest request) {
        ProjectMember actor = access.requireRole(projectId, actorId, ProjectRole.OWNER, ProjectRole.ADMIN);
        ProjectMember target = members.findByProjectIdAndUserId(projectId, targetUserId)
                .orElseThrow(() -> ApiException.notFound("Member not found"));
        if (target.getRole() == ProjectRole.OWNER) {
            throw ApiException.badRequest("The owner's role cannot be changed");
        }
        if (request.role() == ProjectRole.OWNER) {
            throw ApiException.badRequest("The OWNER role cannot be granted");
        }
        boolean touchesAdmin = request.role() == ProjectRole.ADMIN || target.getRole() == ProjectRole.ADMIN;
        if (touchesAdmin && actor.getRole() != ProjectRole.OWNER) {
            throw ApiException.forbidden("Only the project owner can grant or change the ADMIN role");
        }
        target.setRole(request.role());
        members.saveAndFlush(target);
        return MemberResponse.from(target);
    }

    /** A member may remove themselves (leave); OWNER/ADMIN may remove others. The owner can never be removed. */
    @Transactional
    public void remove(Long actorId, Long projectId, Long targetUserId) {
        ProjectMember actor = access.requireMembership(projectId, actorId);
        ProjectMember target = members.findByProjectIdAndUserId(projectId, targetUserId)
                .orElseThrow(() -> ApiException.notFound("Member not found"));
        if (target.getRole() == ProjectRole.OWNER) {
            throw ApiException.badRequest("The project owner cannot be removed; delete the project instead");
        }
        if (!actorId.equals(targetUserId)) {
            access.checkRole(actor, ProjectRole.OWNER, ProjectRole.ADMIN);
            if (target.getRole() == ProjectRole.ADMIN && actor.getRole() != ProjectRole.OWNER) {
                throw ApiException.forbidden("Only the project owner can remove an ADMIN");
            }
        }
        members.delete(target);
        // A task's assignee must be a project member, so release the leaving member's tasks.
        tasks.unassignInProject(projectId, targetUserId, Instant.now());
    }
}
