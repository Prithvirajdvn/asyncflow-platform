package com.asyncflow.project.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.dto.AddMemberRequest;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ProjectMemberServiceTest {

    private static final long PROJECT_ID = 1L;

    @Mock
    private ProjectMemberRepository members;
    @Mock
    private UserRepository users;
    @Mock
    private TaskRepository tasks;

    private ProjectMemberService service;
    private Project project;

    @BeforeEach
    void setUp() {
        service = new ProjectMemberService(members, users, tasks, new ProjectAccessService(members));
        project = new Project("Project", null, user(1, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
    }

    @Test
    void adminCannotGrantAdminRole() {
        givenMembership(2, ProjectRole.ADMIN);

        assertThatThrownBy(() -> service.add(2L, PROJECT_ID, new AddMemberRequest("new@example.com", ProjectRole.ADMIN)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(members, never()).save(any());
    }

    @Test
    void ownerRoleCannotBeGranted() {
        givenMembership(1, ProjectRole.OWNER);

        assertThatThrownBy(() -> service.add(1L, PROJECT_ID, new AddMemberRequest("new@example.com", ProjectRole.OWNER)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void plainMemberCannotAddMembers() {
        givenMembership(3, ProjectRole.MEMBER);

        assertThatThrownBy(() -> service.add(3L, PROJECT_ID, new AddMemberRequest("new@example.com", ProjectRole.VIEWER)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
    }

    @Test
    void ownerCannotBeRemoved() {
        ProjectMember owner = givenMembership(1, ProjectRole.OWNER);

        assertThatThrownBy(() -> service.remove(1L, PROJECT_ID, 1L))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
        verify(members, never()).delete(owner);
    }

    @Test
    void memberCanLeaveAndTheirTasksAreUnassigned() {
        ProjectMember member = givenMembership(2, ProjectRole.MEMBER);

        service.remove(2L, PROJECT_ID, 2L);

        verify(members).delete(member);
        verify(tasks).unassignInProject(eq(PROJECT_ID), eq(2L), any(Instant.class));
    }

    @Test
    void plainMemberCannotRemoveOthers() {
        givenMembership(2, ProjectRole.MEMBER);
        givenMembership(3, ProjectRole.MEMBER);

        assertThatThrownBy(() -> service.remove(2L, PROJECT_ID, 3L))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(members, never()).delete(any());
    }

    @Test
    void adminCannotRemoveAnotherAdmin() {
        givenMembership(2, ProjectRole.ADMIN);
        givenMembership(3, ProjectRole.ADMIN);

        assertThatThrownBy(() -> service.remove(2L, PROJECT_ID, 3L))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
    }

    private ProjectMember givenMembership(long userId, ProjectRole role) {
        ProjectMember member = new ProjectMember(project, user(userId, "user" + userId), role);
        when(members.findByProjectIdAndUserId(PROJECT_ID, userId)).thenReturn(Optional.of(member));
        return member;
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
