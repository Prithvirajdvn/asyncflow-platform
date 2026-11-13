package com.asyncflow.project.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.project.dto.CreateProjectRequest;
import com.asyncflow.project.dto.ProjectResponse;
import com.asyncflow.project.dto.UpdateProjectRequest;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.repository.ProjectRepository;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ProjectServiceTest {

    private static final long PROJECT_ID = 1L;

    @Mock
    private ProjectRepository projects;
    @Mock
    private ProjectMemberRepository members;
    @Mock
    private UserRepository users;

    private ProjectService service;
    private Project project;

    @BeforeEach
    void setUp() {
        service = new ProjectService(projects, members, users, new ProjectAccessService(members));
        project = new Project("Old name", "Old description", user(1, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
    }

    @Test
    void creatingAProjectMakesTheCallerItsOwnerMember() {
        User owner = user(1, "owner");
        when(users.getReferenceById(1L)).thenReturn(owner);
        when(projects.save(any(Project.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ProjectResponse response = service.create(1L, new CreateProjectRequest("  New project ", "About it"));

        assertThat(response.name()).isEqualTo("New project");
        assertThat(response.myRole()).isEqualTo(ProjectRole.OWNER);
        assertThat(response.ownerId()).isEqualTo(1L);
        ArgumentCaptor<ProjectMember> member = ArgumentCaptor.forClass(ProjectMember.class);
        verify(members).save(member.capture());
        assertThat(member.getValue().getRole()).isEqualTo(ProjectRole.OWNER);
        assertThat(member.getValue().getUser()).isSameAs(owner);
    }

    @Test
    void listingShowsTheCallersRoleInEachProject() {
        Project other = new Project("Other", null, user(9, "someone"));
        ReflectionTestUtils.setField(other, "id", 2L);
        when(members.findAllWithProjectByUserId(1L)).thenReturn(List.of(
                new ProjectMember(project, user(1, "owner"), ProjectRole.OWNER),
                new ProjectMember(other, user(1, "owner"), ProjectRole.VIEWER)));

        List<ProjectResponse> responses = service.listMine(1L);

        assertThat(responses).extracting(ProjectResponse::myRole).containsExactly(ProjectRole.OWNER, ProjectRole.VIEWER);
    }

    @Test
    void aNonMemberGetsNotFound() {
        when(members.findByProjectIdAndUserId(PROJECT_ID, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(7L, PROJECT_ID))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
    }

    @Test
    void onlyTheOwnerMayUpdateTheProject() {
        givenMembership(2, ProjectRole.ADMIN);

        assertThatThrownBy(() -> service.update(2L, PROJECT_ID, new UpdateProjectRequest("New", null)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(projects, never()).saveAndFlush(any());
    }

    @Test
    void theOwnerChangesOnlyTheFieldsThatWereSent() {
        givenMembership(1, ProjectRole.OWNER);

        ProjectResponse response = service.update(1L, PROJECT_ID, new UpdateProjectRequest(" New name ", null));

        assertThat(response.name()).isEqualTo("New name");
        assertThat(response.description()).isEqualTo("Old description");
        verify(projects).saveAndFlush(project);
    }

    @Test
    void anUpdateWithNothingToChangeIsRejected() {
        givenMembership(1, ProjectRole.OWNER);

        assertThatThrownBy(() -> service.update(1L, PROJECT_ID, new UpdateProjectRequest(null, null)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void onlyTheOwnerMayDeleteTheProject() {
        givenMembership(2, ProjectRole.ADMIN);

        assertThatThrownBy(() -> service.delete(2L, PROJECT_ID))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(projects, never()).deleteById(any());
    }

    @Test
    void theOwnerDeletesTheProjectAndItIsFlushedAtOnce() {
        givenMembership(1, ProjectRole.OWNER);

        service.delete(1L, PROJECT_ID);

        verify(projects).deleteById(PROJECT_ID);
        verify(projects).flush();
    }

    // ---- helpers ----

    private void givenMembership(long userId, ProjectRole role) {
        when(members.findByProjectIdAndUserId(PROJECT_ID, userId))
                .thenReturn(Optional.of(new ProjectMember(project, user(userId, "user" + userId), role)));
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
