package com.asyncflow.comment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.service.ActivityService;
import com.asyncflow.comment.dto.CommentResponse;
import com.asyncflow.comment.dto.CreateCommentRequest;
import com.asyncflow.comment.entity.TaskComment;
import com.asyncflow.comment.repository.TaskCommentRepository;
import com.asyncflow.common.exception.ApiException;
import com.asyncflow.notification.service.NotificationService;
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
class CommentServiceTest {

    private static final long PROJECT_ID = 1L;
    private static final long TASK_ID = 5L;

    @Mock
    private TaskCommentRepository comments;
    @Mock
    private TaskRepository tasks;
    @Mock
    private ProjectMemberRepository members;
    @Mock
    private ActivityService activity;
    @Mock
    private NotificationService notifications;

    private CommentService service;
    private Project project;
    private Task task;

    @BeforeEach
    void setUp() {
        TaskAccessService taskAccess = new TaskAccessService(tasks, new ProjectAccessService(members));
        service = new CommentService(comments, taskAccess, activity, notifications);
        project = new Project("Project", null, user(99, "owner"));
        ReflectionTestUtils.setField(project, "id", PROJECT_ID);
        task = new Task(project, "Task", user(99, "owner"));
        ReflectionTestUtils.setField(task, "id", TASK_ID);
        when(tasks.findWithDetailsById(TASK_ID)).thenReturn(Optional.of(task));
    }

    @Test
    void aViewerCanComment() {
        User viewer = user(2, "viewer");
        when(members.findByProjectIdAndUserId(PROJECT_ID, 2L))
                .thenReturn(Optional.of(new ProjectMember(project, viewer, ProjectRole.VIEWER)));

        CommentResponse response = service.add(2L, TASK_ID, new CreateCommentRequest("  Looks good  "));

        assertThat(response.body()).isEqualTo("Looks good");
        assertThat(response.author().id()).isEqualTo(2L);
        verify(comments).save(any(TaskComment.class));
        verify(activity).record(eq(task), eq(viewer), eq(ActivityAction.COMMENT_ADDED), eq("Looks good"));
        verify(notifications).commentAdded(task, viewer);
    }

    @Test
    void aNonMemberGetsNotFoundAndNothingIsSaved() {
        when(members.findByProjectIdAndUserId(PROJECT_ID, 7L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.add(7L, TASK_ID, new CreateCommentRequest("Hello")))
                .isInstanceOf(ApiException.class)
                .hasFieldOrPropertyWithValue("status", HttpStatus.NOT_FOUND);
        verify(comments, never()).save(any());
    }

    @Test
    void longCommentsAreShortenedInTheHistory() {
        User member = user(3, "member");
        when(members.findByProjectIdAndUserId(PROJECT_ID, 3L))
                .thenReturn(Optional.of(new ProjectMember(project, member, ProjectRole.MEMBER)));

        service.add(3L, TASK_ID, new CreateCommentRequest("x".repeat(300)));

        ArgumentCaptor<String> details = ArgumentCaptor.forClass(String.class);
        verify(activity).record(eq(task), eq(member), eq(ActivityAction.COMMENT_ADDED), details.capture());
        assertThat(details.getValue()).hasSize(100).endsWith("...");
    }

    private User user(long id, String name) {
        User user = new User(name + "@example.com", name, "hash", Role.USER);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
