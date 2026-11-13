package com.asyncflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.common.exception.ApiException;
import com.asyncflow.notification.dto.NotificationResponse;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.entity.Project;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notifications;
    @Mock
    private ApplicationEventPublisher events;

    private NotificationService service;
    private Project project;

    @BeforeEach
    void setUp() {
        service = new NotificationService(notifications, events);
        project = new Project("Project", null, user(99, "owner"));
        ReflectionTestUtils.setField(project, "id", 1L);
    }

    @Test
    void taskAssignedPublishesAnEventWithPlainIdsAndNothingIsSavedYet() {
        User actor = user(1, "actor");
        User assignee = user(2, "assignee");
        Task task = task(user(3, "creator"), assignee);

        service.taskAssigned(task, actor, assignee);

        TaskNotificationEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(NotificationType.TASK_ASSIGNED);
        assertThat(event.taskId()).isEqualTo(5L);
        assertThat(event.taskTitle()).isEqualTo("Fix bug");
        assertThat(event.projectId()).isEqualTo(1L);
        assertThat(event.actorId()).isEqualTo(1L);
        assertThat(event.actorUsername()).isEqualTo("actor");
        assertThat(event.assigneeId()).isEqualTo(2L);
        assertThat(event.creatorId()).isEqualTo(3L);
        verifyNoNotificationRowWasSaved();
    }

    @Test
    void statusChangedPublishesAnEventWithBothStatuses() {
        User actor = user(1, "actor");
        Task task = task(user(3, "creator"), user(2, "assignee"));

        service.statusChanged(task, actor, TaskStatus.TODO, TaskStatus.COMPLETED);

        TaskNotificationEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(NotificationType.TASK_STATUS_CHANGED);
        assertThat(event.fromStatus()).isEqualTo(TaskStatus.TODO);
        assertThat(event.toStatus()).isEqualTo(TaskStatus.COMPLETED);
        assertThat(event.assigneeId()).isEqualTo(2L);
        verifyNoNotificationRowWasSaved();
    }

    @Test
    void commentAddedPublishesAnEventForTheTask() {
        User actor = user(1, "actor");
        Task task = task(user(3, "creator"), null);

        service.commentAdded(task, actor);

        TaskNotificationEvent event = publishedEvent();
        assertThat(event.type()).isEqualTo(NotificationType.COMMENT_ADDED);
        assertThat(event.assigneeId()).isNull();
        assertThat(event.creatorId()).isEqualTo(3L);
        verifyNoNotificationRowWasSaved();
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

    private TaskNotificationEvent publishedEvent() {
        ArgumentCaptor<TaskNotificationEvent> captor = ArgumentCaptor.forClass(TaskNotificationEvent.class);
        verify(events).publishEvent(captor.capture());
        return captor.getValue();
    }

    private void verifyNoNotificationRowWasSaved() {
        org.mockito.Mockito.verifyNoInteractions(notifications);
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
