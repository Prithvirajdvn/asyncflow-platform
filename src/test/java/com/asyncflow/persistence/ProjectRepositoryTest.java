package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.repository.ProjectRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.User;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

class ProjectRepositoryTest extends RepositoryTestBase {

    @Autowired
    private ProjectRepository projectRepository;
    @Autowired
    private ProjectMemberRepository memberRepository;
    @Autowired
    private TaskRepository taskRepository;

    @Test
    void userCannotBeAddedToTheSameProjectTwice() {
        User owner = persistUser("owner");
        Project project = persistProject(owner);
        memberRepository.saveAndFlush(new ProjectMember(project, owner, ProjectRole.OWNER));

        assertThatThrownBy(() -> memberRepository.saveAndFlush(
                new ProjectMember(project, owner, ProjectRole.MEMBER)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsMembershipByProjectAndUser() {
        User owner = persistUser("owner");
        User outsider = persistUser("outsider");
        Project project = persistProject(owner);
        memberRepository.saveAndFlush(new ProjectMember(project, owner, ProjectRole.OWNER));

        assertThat(memberRepository.findByProjectIdAndUserId(project.getId(), owner.getId()))
                .get().extracting(ProjectMember::getRole).isEqualTo(ProjectRole.OWNER);
        assertThat(memberRepository.existsByProjectIdAndUserId(project.getId(), outsider.getId())).isFalse();
    }

    @Test
    void listsOnlyProjectsTheUserBelongsTo() {
        User alice = persistUser("alice");
        User bob = persistUser("bob");
        Project aliceProject = persistProject(alice);
        Project bobProject = persistProject(bob);
        memberRepository.saveAndFlush(new ProjectMember(aliceProject, alice, ProjectRole.OWNER));
        memberRepository.saveAndFlush(new ProjectMember(bobProject, bob, ProjectRole.OWNER));
        em.clear();

        List<ProjectMember> memberships = memberRepository.findAllWithProjectByUserId(alice.getId());

        assertThat(memberships).hasSize(1);
        assertThat(memberships.get(0).getProject().getId()).isEqualTo(aliceProject.getId());
    }

    @Test
    void deletingProjectCascadesToTasksAndMembers() {
        User owner = persistUser("owner");
        Project project = persistProject(owner);
        ProjectMember member = memberRepository.saveAndFlush(new ProjectMember(project, owner, ProjectRole.OWNER));
        Task task = persistTask(project, owner, "Task");
        em.clear();

        projectRepository.deleteById(project.getId());
        projectRepository.flush();
        em.clear();

        assertThat(taskRepository.existsById(task.getId())).isFalse();
        assertThat(memberRepository.existsById(member.getId())).isFalse();
    }
}
