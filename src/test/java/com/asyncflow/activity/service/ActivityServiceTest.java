package com.asyncflow.activity.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.asyncflow.activity.dto.ActivityResponse;
import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.entity.TaskActivity;
import com.asyncflow.activity.repository.TaskActivityRepository;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.service.ProjectAccessService;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.task.service.TaskAccessService;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ActivityServiceTest {

    private static final long PROJECT_ID = 1L;
    private static final long TASK_ID = 5L;

    @Mock
    private TaskActivityRepository activities;
    @Mock
    private TaskRepository tasks;
    @Mock
    private ProjectMemberRepository members;

    private ActivityService service;
    private Project project;
    private Task task;
    private User actor;

    @BeforeEach
    void setUp() {
        service = new ActivityService(activities, new TaskAccessService(tasks, new ProjectAccessService(members)));
        actor = user(2, "actor");
        project = new Project("Project", null, user(99, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
        task = new Task(project, "Task", actor);
        ReflectionTestUtils.setField(task, "id", TASK_ID);
    }

    @Test
    void recordStoresWhoDidWhatToWhichTask() {
        service.record(task, actor, ActivityAction.STATUS_CHANGED, "TODO -> IN_PROGRESS");

        TaskActivity saved = captureSaved();
        assertThat(saved.getActor()).isSameAs(actor);
        assertThat(saved.getTask()).isSameAs(task);
        assertThat(saved.getProject()).isSameAs(project);
        assertThat(saved.getAction()).isEqualTo(ActivityAction.STATUS_CHANGED);
        assertThat(saved.getDetails()).isEqualTo("TODO -> IN_PROGRESS");
    }

    @Test
    void veryLongDetailsAreCutToFitTheColumn() {
        service.record(task, actor, ActivityAction.COMMENT_ADDED, "x".repeat(600));

        assertThat(captureSaved().getDetails()).hasSize(500).endsWith("...");
    }

    @Test
    void aNonMemberCannotReadTheHistory() {
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        when(members.findByProjectIdAndUserId(PROJECT_ID, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.list(7L, TASK_ID, PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
        verifyNoInteractions(activities);
    }

    @Test
    void aMemberSeesTheHistoryEvenAsAViewer() {
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        when(members.findByProjectIdAndUserId(PROJECT_ID, 3L))
                .thenReturn(Optional.of(new ProjectMember(project, user(3, "viewer"), ProjectRole.VIEWER)));
        Pageable pageable = PageRequest.of(0, 20);
        when(activities.findByTaskId(TASK_ID, pageable)).thenReturn(new PageImpl<>(
                List.of(new TaskActivity(project, task, actor, ActivityAction.TASK_CREATED, "Task")), pageable, 1));

        PageResponse<ActivityResponse> page = service.list(3L, TASK_ID, pageable);

        assertThat(page.totalElements()).isEqualTo(1);
        assertThat(page.content().get(0).action()).isEqualTo(ActivityAction.TASK_CREATED);
        assertThat(page.content().get(0).actor().id()).isEqualTo(2L);
    }

    private TaskActivity captureSaved() {
        ArgumentCaptor<TaskActivity> captor = ArgumentCaptor.forClass(TaskActivity.class);
        verify(activities).save(captor.capture());
        return captor.getValue();
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
