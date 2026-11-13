package com.asyncflow.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.service.ActivityService;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.notification.service.NotificationService;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.project.service.ProjectAccessService;
import com.asyncflow.task.dto.CreateTaskRequest;
import com.asyncflow.task.dto.TaskResponse;
import com.asyncflow.task.dto.UpdateTaskRequest;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskPriority;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

/** Pure unit tests: repositories are mocked, so these check the business rules only. */
@ExtendWith(MockitoExtension.class)
class TaskServiceTest {

    private static final long PROJECT_ID = 1L;
    private static final long TASK_ID = 5L;

    @Mock
    private TaskRepository tasks;
    @Mock
    private ProjectMemberRepository members;
    @Mock
    private ActivityService activity;
    @Mock
    private NotificationService notifications;

    private TaskService service;
    private Project project;

    @BeforeEach
    void setUp() {
        service = new TaskService(tasks, members, new ProjectAccessService(members), activity, notifications);
        project = new Project("Project", null, user(100, "someone"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
    }

    @Test
    void viewerCannotCreateTask() {
        givenMembership(2, ProjectRole.VIEWER);

        assertThatThrownBy(() -> service.create(2L, PROJECT_ID, new CreateTaskRequest("Title", null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(tasks, never()).save(any());
    }

    @Test
    void memberCreatesTaskAsTodoWithDefaultPriority() {
        givenMembership(3, ProjectRole.MEMBER);

        TaskResponse response = service.create(3L, PROJECT_ID, new CreateTaskRequest("  Write docs  ", null, null, null, null));

        assertThat(response.title()).isEqualTo("Write docs");
        assertThat(response.status()).isEqualTo(TaskStatus.TODO);
        assertThat(response.priority().name()).isEqualTo("MEDIUM");
        assertThat(response.creator().id()).isEqualTo(3L);
        verify(tasks).save(any(Task.class));
    }

    @Test
    void assigneeMustBeProjectMember() {
        givenMembership(3, ProjectRole.MEMBER);
        when(members.findByProjectIdAndUserId(PROJECT_ID, 99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.create(3L, PROJECT_ID, new CreateTaskRequest("Title", null, null, 99L, null)))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void nonMemberSeesTaskAsNotFound() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        when(members.findByProjectIdAndUserId(PROJECT_ID, 9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.get(9L, TASK_ID))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
    }

    @Test
    void staleVersionIsRejectedWithConflict() {
        Task task = task(user(2, "creator"), 3);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);
        UpdateTaskRequest request = new UpdateTaskRequest(2L, null, null, TaskStatus.COMPLETED, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(2L, TASK_ID, request))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.CONFLICT);
        verify(tasks, never()).saveAndFlush(any());
    }

    @Test
    void updateWithCurrentVersionAppliesChange() {
        Task task = task(user(2, "creator"), 3);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);
        UpdateTaskRequest request = new UpdateTaskRequest(3L, null, null, TaskStatus.IN_PROGRESS, null, null, null, null, null);

        TaskResponse response = service.update(2L, TASK_ID, request);

        assertThat(response.status()).isEqualTo(TaskStatus.IN_PROGRESS);
        verify(tasks).saveAndFlush(task);
    }

    @Test
    void emptyPatchIsRejected() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);
        UpdateTaskRequest request = new UpdateTaskRequest(0L, null, null, null, null, null, null, null, null);

        assertThatThrownBy(() -> service.update(2L, TASK_ID, request))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.BAD_REQUEST);
    }

    @Test
    void memberCannotDeleteSomeoneElsesTask() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(3, ProjectRole.MEMBER);

        assertThatThrownBy(() -> service.delete(3L, TASK_ID))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.FORBIDDEN);
        verify(tasks, never()).delete(any(Task.class));
    }

    @Test
    void creatorMemberCanDeleteOwnTask() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);

        service.delete(2L, TASK_ID);

        verify(tasks).delete(task);
    }

    @Test
    void adminCanDeleteAnyTask() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(4, ProjectRole.ADMIN);

        service.delete(4L, TASK_ID);

        verify(tasks).delete(task);
    }

    @Test
    void createRecordsTheCreationInTheHistory() {
        givenMembership(3, ProjectRole.MEMBER);

        service.create(3L, PROJECT_ID, new CreateTaskRequest("  Write docs ", null, null, null, null));

        verify(activity).record(any(Task.class), any(User.class), eq(ActivityAction.TASK_CREATED), eq("Write docs"));
        verifyNoInteractions(notifications);
    }

    @Test
    void createWithAssigneeRecordsAssignmentAndNotifiesTheAssignee() {
        givenMembership(3, ProjectRole.MEMBER);
        givenMembership(4, ProjectRole.MEMBER);

        service.create(3L, PROJECT_ID, new CreateTaskRequest("Task", null, null, 4L, null));

        verify(activity).record(any(Task.class), any(User.class), eq(ActivityAction.TASK_ASSIGNED), eq("Assigned to user4"));
        verify(notifications).taskAssigned(any(Task.class), any(User.class), any(User.class));
    }

    @Test
    void statusChangeIsRecordedAndNotified() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);

        service.update(2L, TASK_ID, new UpdateTaskRequest(0L, null, null, TaskStatus.IN_PROGRESS, null, null, null, null, null));

        verify(activity).record(any(Task.class), any(User.class), eq(ActivityAction.STATUS_CHANGED), eq("TODO -> IN_PROGRESS"));
        verify(notifications).statusChanged(any(Task.class), any(User.class), eq(TaskStatus.TODO), eq(TaskStatus.IN_PROGRESS));
    }

    @Test
    void priorityChangeIsRecordedButDoesNotNotify() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);

        service.update(2L, TASK_ID, new UpdateTaskRequest(0L, null, null, null, TaskPriority.HIGH, null, null, null, null));

        verify(activity).record(any(Task.class), any(User.class), eq(ActivityAction.PRIORITY_CHANGED), eq("MEDIUM -> HIGH"));
        verifyNoInteractions(notifications);
    }

    @Test
    void settingTheSameStatusAgainWritesNothingToTheHistory() {
        Task task = task(user(2, "creator"), 0);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
        givenMembership(2, ProjectRole.MEMBER);

        service.update(2L, TASK_ID, new UpdateTaskRequest(0L, null, null, TaskStatus.TODO, null, null, null, null, null));

        verify(activity, never()).record(any(), any(), any(), any());
        verifyNoInteractions(notifications);
    }

    // ---- helpers ----

    private void givenMembership(long userId, ProjectRole role) {
        when(members.findByProjectIdAndUserId(PROJECT_ID, userId))
                .thenReturn(Optional.of(new ProjectMember(project, user(userId, "user" + userId), role)));
    }

    private Task task(User creator, long version) {
        Task task = new Task(project, "Existing task", creator);
        ReflectionTestUtils.setField(task, "id", TASK_ID);
        ReflectionTestUtils.setField(task, "version", version);
        return task;
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
