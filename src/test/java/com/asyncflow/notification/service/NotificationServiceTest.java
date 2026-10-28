package com.asyncflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.notification.dto.NotificationResponse;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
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
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    private static final long PROJECT_ID = 1L;

    @Mock
    private NotificationRepository notifications;
    @Mock
    private ProjectMemberRepository members;

    private NotificationService service;
    private Project project;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, members);
        project = new Project("Project", null, user(99, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
    }

    @Test
    void statusChangeNotifiesAssigneeAndCreatorButNotTheActor() {
        User actor = user(1, "actor");
        User assignee = user(2, "assignee");
        User creator = user(3, "creator");
        Task task = task(creator, assignee);
        when(members.existsByProjectIdAndUserId(PROJECT_ID, 2L)).thenReturn(true);
        when(members.existsByProjectIdAndUserId(PROJECT_ID, 3L)).thenReturn(true);

        service.statusChanged(task, actor, TaskStatus.TODO, TaskStatus.COMPLETED);

        List<Notification> saved = captureSaved(2);
        assertThat(saved).extracting(n -> n.getRecipient().getId()).containsExactlyInAnyOrder(2L, 3L);
        assertThat(saved).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.TASK_STATUS_CHANGED);
            assertThat(n.getMessage()).contains("actor", "Fix bug", "TODO", "COMPLETED");
        });
    }

    @Test
    void actorIsNeverNotifiedAboutTheirOwnAction() {
        User actor = user(1, "actor");
        Task task = task(actor, actor);

        service.commentAdded(task, actor);

        verify(notifications, never()).save(any());
    }

    @Test
    void aCreatorWhoLeftTheProjectIsSkipped() {
        User actor = user(1, "actor");
        User assignee = user(2, "assignee");
        User creator = user(3, "creator");
        Task task = task(creator, assignee);
        when(members.existsByProjectIdAndUserId(PROJECT_ID, 2L)).thenReturn(true);
        when(members.existsByProjectIdAndUserId(PROJECT_ID, 3L)).thenReturn(false);

        service.commentAdded(task, actor);

        List<Notification> saved = captureSaved(1);
        assertThat(saved.get(0).getRecipient().getId()).isEqualTo(2L);
        assertThat(saved.get(0).getType()).isEqualTo(NotificationType.COMMENT_ADDED);
    }

    @Test
    void assigningATaskToYourselfCreatesNothing() {
        User actor = user(1, "actor");

        service.taskAssigned(task(actor, actor), actor, actor);

        verify(notifications, never()).save(any());
    }

    @Test
    void assigneeReceivesAnAssignmentNotification() {
        User actor = user(1, "actor");
        User assignee = user(2, "assignee");

        service.taskAssigned(task(actor, assignee), actor, assignee);

        List<Notification> saved = captureSaved(1);
        assertThat(saved.get(0).getRecipient().getId()).isEqualTo(2L);
        assertThat(saved.get(0).getType()).isEqualTo(NotificationType.TASK_ASSIGNED);
        assertThat(saved.get(0).getMessage()).contains("actor", "Fix bug");
    }

    @Test
    void markReadRejectsSomeoneElsesNotification() {
        Notification notification = new Notification(user(2, "owner"), null, NotificationType.COMMENT_ADDED, "hi");
        when(notifications.findById(10L)).thenReturn(Optional.of(notification));

        assertThatThrownBy(() -> service.markRead(9L, 10L))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
    }

    @Test
    void markReadKeepsTheFirstReadTimeWhenCalledTwice() {
        Notification notification = new Notification(user(2, "owner"), null, NotificationType.COMMENT_ADDED, "hi");
        when(notifications.findById(10L)).thenReturn(Optional.of(notification));

        NotificationResponse first = service.markRead(2L, 10L);
        NotificationResponse second = service.markRead(2L, 10L);

        assertThat(first.read()).isTrue();
        assertThat(second.readAt()).isEqualTo(first.readAt());
    }

    // ---- helpers ----

    private List<Notification> captureSaved(int expectedCount) {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(expectedCount)).save(captor.capture());
        return captor.getAllValues();
    }

    private Task task(User creator, User assignee) {
        Task task = new Task(project, "Fix bug", creator);
        task.setAssignee(assignee);
        ReflectionTestUtils.setField(task, "id", 5L);
        return task;
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
