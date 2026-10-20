package com.asyncflow.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.asyncflow.notification.entity.Notification;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.repository.NotificationRepository;
import com.asyncflow.task.entity.Task;
import com.asyncflow.task.repository.TaskRepository;
import com.asyncflow.user.entity.User;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class NotificationRepositoryTest extends RepositoryTestBase {

    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private TaskRepository taskRepository;

    @Test
    void countsOnlyUnreadNotificationsOfTheRecipient() {
        User alice = persistUser("alice");
        User bob = persistUser("bob");
        Task task = persistTask(persistProject(alice), alice, "Task");

        Notification read = em.persist(new Notification(alice, task, NotificationType.TASK_ASSIGNED, "read one"));
        read.markRead(Instant.now());
        em.persist(new Notification(alice, task, NotificationType.COMMENT_ADDED, "unread one"));
        em.persist(new Notification(bob, task, NotificationType.COMMENT_ADDED, "bob's"));
        em.flush();

        assertThat(notificationRepository.countByRecipientIdAndReadAtIsNull(alice.getId())).isEqualTo(1);
    }

    @Test
    void deletingTaskKeepsNotificationButClearsTaskReference() {
        User alice = persistUser("alice");
        Task task = persistTask(persistProject(alice), alice, "Task");
        Notification notification = em.persistAndFlush(
                new Notification(alice, task, NotificationType.TASK_ASSIGNED, "assigned"));
        em.clear();

        taskRepository.deleteById(task.getId());
        taskRepository.flush();
        em.clear();

        Notification reloaded = notificationRepository.findById(notification.getId()).orElseThrow();
        assertThat(reloaded.getTask()).isNull();
    }
}
