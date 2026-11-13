package com.asyncflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.entity.Project;
import com.asyncflow.project.repository.ProjectMemberRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.entity.TaskStatus;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import com.asyncflow.user.repository.UserRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotificationCreatorTest {

    private static final long PROJECT_ID = 1L;
    private static final long TASK_ID = 5L;

    @Mock
    private NotificationRepository notifications;
    @Mock
    private ProjectMemberRepository members;
    @Mock
    private UserRepository users;
    @Mock
    private TaskRepository tasks;

    private NotificationCreator creator;

    @BeforeEach
    void setUp() {
        creator = new NotificationCreator(notifications, members, users, tasks);
        Project project = new Project("Project", null, user(99, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
        Task task = new Task(project, "Fix bug", user(3, "creator"));
        ReflectionTestUtils.setField(task, "id", TASK_ID);
        // only used when a recipient is saved, so they are lenient
        org.mockito.Mockito.lenient().when(tasks.getReferenceById(TASK_ID)).thenReturn(task);
        org.mockito.Mockito.lenient().when(users.getReferenceById(org.mockito.ArgumentMatchers.anyLong()))
                .thenAnswer(invocation -> user(invocation.<Long>getArgument(0), "user" + invocation.getArgument(0)));
    }

    @Test
    void statusChangeNotifiesAssigneeAndCreatorButNotTheActor() {
        givenTaskExists();
        givenMember(2, true);
        givenMember(3, true);

        int created = creator.createFor(event(NotificationType.TASK_STATUS_CHANGED, 1L, 2L, 3L, "Fix bug"));

        assertThat(created).isEqualTo(2);
        List<Notification> saved = captureSaved(2);
        assertThat(saved).extracting(n -> n.getRecipient().getId()).containsExactlyInAnyOrder(2L, 3L);
        assertThat(saved).allSatisfy(n -> {
            assertThat(n.getType()).isEqualTo(NotificationType.TASK_STATUS_CHANGED);
            assertThat(n.getMessage()).contains("actor", "Fix bug", "TODO", "COMPLETED");
        });
    }

    @Test
    void theActorIsNeverNotifiedAboutTheirOwnAction() {
        givenTaskExists();

        int created = creator.createFor(event(NotificationType.COMMENT_ADDED, 1L, 1L, 1L, "Fix bug"));

        assertThat(created).isZero();
        verify(notifications, never()).save(any());
    }

    @Test
    void aCreatorWhoLeftTheProjectIsSkipped() {
        givenTaskExists();
        givenMember(2, true);
        givenMember(3, false);

        int created = creator.createFor(event(NotificationType.COMMENT_ADDED, 1L, 2L, 3L, "Fix bug"));

        assertThat(created).isEqualTo(1);
        assertThat(captureSaved(1).get(0).getRecipient().getId()).isEqualTo(2L);
    }

    @Test
    void anAssignmentNotifiesOnlyTheNewAssignee() {
        givenTaskExists();
        givenMember(2, true);

        int created = creator.createFor(event(NotificationType.TASK_ASSIGNED, 1L, 2L, 3L, "Fix bug"));

        assertThat(created).isEqualTo(1);
        Notification saved = captureSaved(1).get(0);
        assertThat(saved.getRecipient().getId()).isEqualTo(2L);
        assertThat(saved.getType()).isEqualTo(NotificationType.TASK_ASSIGNED);
        assertThat(saved.getMessage()).contains("actor", "assigned you", "Fix bug");
        verify(members, never()).existsByProjectIdAndUserId(PROJECT_ID, 3L); // the creator is not a recipient here
    }

    @Test
    void assigningATaskToYourselfCreatesNothing() {
        givenTaskExists();

        int created = creator.createFor(event(NotificationType.TASK_ASSIGNED, 1L, 1L, 3L, "Fix bug"));

        assertThat(created).isZero();
        verify(notifications, never()).save(any());
    }

    @Test
    void aTaskDeletedBeforeTheBackgroundStepRunsCreatesNothing() {
        when(tasks.existsById(TASK_ID)).thenReturn(false);

        int created = creator.createFor(event(NotificationType.COMMENT_ADDED, 1L, 2L, 3L, "Fix bug"));

        assertThat(created).isZero();
        verifyNoInteractions(notifications, members);
    }

    @Test
    void aVeryLongTitleStillFitsTheMessageColumn() {
        givenTaskExists();
        givenMember(2, true);

        creator.createFor(event(NotificationType.TASK_ASSIGNED, 1L, 2L, 3L, "x".repeat(600)));

        assertThat(captureSaved(1).get(0).getMessage()).hasSize(500).endsWith("...");
    }

    // ---- helpers ----

    private void givenTaskExists() {
        when(tasks.existsById(TASK_ID)).thenReturn(true);
    }

    private void givenMember(long userId, boolean isMember) {
        when(members.existsByProjectIdAndUserId(PROJECT_ID, userId)).thenReturn(isMember);
    }

    private TaskNotificationEvent event(NotificationType type, Long actorId, Long assigneeId, Long creatorId, String title) {
        return new TaskNotificationEvent(type, TASK_ID, title, PROJECT_ID, actorId, "actor", assigneeId, creatorId,
                type == NotificationType.TASK_STATUS_CHANGED ? TaskStatus.TODO : null,
                type == NotificationType.TASK_STATUS_CHANGED ? TaskStatus.COMPLETED : null);
    }

    private List<Notification> captureSaved(int expectedCount) {
        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notifications, times(expectedCount)).save(captor.capture());
        return captor.getAllValues();
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
