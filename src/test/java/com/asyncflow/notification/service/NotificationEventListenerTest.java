package com.asyncflow.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import com.asyncflow.notification.entity.NotificationType;
import com.asyncflow.notification.event.NotificationEventListener;
import com.asyncflow.notification.event.TaskNotificationEvent;
import com.asyncflow.testsupport.CapturingAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

@ExtendWith(MockitoExtension.class)
class NotificationEventListenerTest {

    private static final TaskNotificationEvent EVENT = new TaskNotificationEvent(NotificationType.TASK_ASSIGNED,
            5L, "Fix bug", 1L, 1L, "actor", 2L, 3L, null, null);

    @Mock
    private NotificationCreator creator;

    private NotificationEventListener listener;
    private CapturingAppender logs;

    @BeforeEach
    void setUp() {
        listener = new NotificationEventListener(creator);
        logs = CapturingAppender.attachTo(NotificationEventListener.class);
    }

    @AfterEach
    void tearDown() {
        logs.detachFrom(NotificationEventListener.class);
        MDC.clear();
    }

    @Test
    void logsHowManyNotificationsWereCreatedWithTheTaskIdAndThenClearsIt() {
        when(creator.createFor(EVENT)).thenReturn(2);

        listener.onTaskEvent(EVENT);

        assertThat(logs.events()).anySatisfy(e -> {
            assertThat(e.getLevel()).isEqualTo(Level.INFO);
            assertThat(e.getFormattedMessage()).contains("Created 2 TASK_ASSIGNED notification(s) for task 5");
            assertThat(e.getMDCPropertyMap()).containsEntry("taskId", "5");
        });
        assertThat(MDC.get("taskId")).isNull();
    }

    @Test
    void aFailureIsLoggedWithTheTaskIdAndNeverRethrown() {
        when(creator.createFor(EVENT)).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> listener.onTaskEvent(EVENT)).doesNotThrowAnyException();

        assertThat(logs.events()).anySatisfy(e -> {
            assertThat(e.getLevel()).isEqualTo(Level.ERROR);
            assertThat(e.getFormattedMessage()).contains("task 5");
            assertThat(e.getThrowableProxy().getMessage()).contains("boom");
            assertThat(e.getMDCPropertyMap()).containsEntry("taskId", "5");
        });
        assertThat(MDC.get("taskId")).isNull();
    }
}
