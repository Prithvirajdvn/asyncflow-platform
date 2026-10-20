package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.asyncflow.project.entity.Project;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

class TaskRepositoryTest extends RepositoryTestBase {

    @Autowired
    private TaskRepository taskRepository;

    @Test
    void newTaskGetsDefaultsAndVersion() {
        User owner = persistUser("owner");
        Task task = persistTask(persistProject(owner), owner, "First task");

        assertThat(task.getStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(task.getPriority()).isEqualTo(TaskPriority.MEDIUM);
        assertThat(task.getVersion()).isEqualTo(0L);
        assertThat(task.getCreatedAt()).isNotNull();
    }

    @Test
    void staleUpdateIsRejectedByOptimisticLocking() {
        User owner = persistUser("owner");
        Task task = persistTask(persistProject(owner), owner, "Original");
        em.clear();

        Task loaded = taskRepository.findById(task.getId()).orElseThrow();
        // Simulate another transaction updating the same row after we loaded it.
        em.getEntityManager()
                .createNativeQuery("update tasks set version = version + 1 where id = :id")
                .setParameter("id", task.getId())
                .executeUpdate();

        loaded.setTitle("Changed from stale copy");

        assertThatThrownBy(() -> taskRepository.flush())
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
    }

    @Test
    void pagesTasksOfOneProjectOnly() {
        User owner = persistUser("owner");
        Project project = persistProject(owner);
        Project other = persistProject(persistUser("other"));
        persistTask(project, owner, "T1");
        persistTask(project, owner, "T2");
        persistTask(project, owner, "T3");
        persistTask(other, owner, "Not in this project");

        Page<Task> page = taskRepository.findByProjectId(
                project.getId(), PageRequest.of(0, 2, Sort.by("id").descending()));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).hasSize(2);
        assertThat(page.getContent().get(0).getTitle()).isEqualTo("T3");
    }
}
