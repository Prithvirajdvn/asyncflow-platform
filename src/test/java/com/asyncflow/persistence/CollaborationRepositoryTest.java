package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.entity.TaskActivity;
import com.asyncflow.activity.repository.TaskActivityRepository;
import com.asyncflow.comment.entity.TaskComment;
import com.asyncflow.comment.repository.TaskCommentRepository;
import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.project.entity.Project;
import com.asyncflow.task.entity.Task;
import com.asyncflow.user.entity.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

class CollaborationRepositoryTest extends RepositoryTestBase {

    @Autowired
    private TaskCommentRepository comments;
    @Autowired
    private TaskActivityRepository activities;
    @Autowired
    private NotificationRepository notifications;

    @Test
    void commentsArePagedOldestFirstWithTheirAuthors() {
        User author = persistUser("author");
        Task task = persistTask(persistProject(author), author, "Task");
        em.persistAndFlush(new TaskComment(task, author, "first"));
        em.persistAndFlush(new TaskComment(task, author, "second"));
        em.persistAndFlush(new TaskComment(task, author, "third"));
        em.clear();

        Page<TaskComment> page = comments.findByTaskId(task.getId(),
                PageRequest.of(0, 2, Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id"))));

        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(page.getContent()).extracting(TaskComment::getBody).containsExactly("first", "second");
        assertThat(page.getContent().get(0).getAuthor().getUsername()).isEqualTo("author");
    }

    @Test
    void commentsOfOtherTasksAreNotReturned() {
        User author = persistUser("author");
        Project project = persistProject(author);
        Task task = persistTask(project, author, "Task");
        Task otherTask = persistTask(project, author, "Other");
        em.persistAndFlush(new TaskComment(task, author, "mine"));
        em.persistAndFlush(new TaskComment(otherTask, author, "not mine"));

        Page<TaskComment> page = comments.findByTaskId(task.getId(), PageRequest.of(0, 10));

        assertThat(page.getContent()).extracting(TaskComment::getBody).containsExactly("mine");
    }

    @Test
    void activityIsReturnedNewestFirst() {
        User actor = persistUser("actor");
        Project project = persistProject(actor);
        Task task = persistTask(project, actor, "Task");
        em.persistAndFlush(new TaskActivity(project, task, actor, ActivityAction.TASK_CREATED, "Task"));
        em.persistAndFlush(new TaskActivity(project, task, actor, ActivityAction.STATUS_CHANGED, "TODO -> IN_PROGRESS"));
        em.persistAndFlush(new TaskActivity(project, task, actor, ActivityAction.COMMENT_ADDED, "Nice"));
        em.clear();

        Page<TaskActivity> page = activities.findByTaskId(task.getId(),
                PageRequest.of(0, 10, Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"))));

        assertThat(page.getContent()).extracting(TaskActivity::getAction)
                .containsExactly(ActivityAction.COMMENT_ADDED, ActivityAction.STATUS_CHANGED, ActivityAction.TASK_CREATED);
        assertThat(page.getContent().get(0).getActor().getUsername()).isEqualTo("actor");
    }

    @Test
    void unreadFilterExcludesReadNotifications() {
        User alice = persistUser("alice");
        Task task = persistTask(persistProject(alice), alice, "Task");
        Notification read = em.persist(new Notification(alice, task, NotificationType.TASK_ASSIGNED, "read one"));
        read.markRead(Instant.now());
        em.persist(new Notification(alice, task, NotificationType.COMMENT_ADDED, "unread one"));
        em.flush();

        Page<Notification> unread = notifications.findByRecipientIdAndReadAtIsNull(alice.getId(), PageRequest.of(0, 10));
        Page<Notification> all = notifications.findByRecipientId(alice.getId(), PageRequest.of(0, 10));

        assertThat(unread.getContent()).extracting(Notification::getMessage).containsExactly("unread one");
        assertThat(all.getTotalElements()).isEqualTo(2);
    }
}
