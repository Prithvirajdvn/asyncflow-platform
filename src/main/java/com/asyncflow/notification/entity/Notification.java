package com.asyncflow.notification.entity;

import com.asyncflow.task.entity.Task;
import com.asyncflow.user.entity.User;
import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "notifications")
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column(nullable = false, length = 500)
    private String message;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Notification() { }

    public Notification(User recipient, Task task, NotificationType type, String message) {
        this.recipient = recipient;
        this.task = task;
        this.type = type;
        this.message = message;
    }

    @PrePersist
    protected void onCreate() { this.createdAt = Instant.now(); }

    public boolean isRead() { return readAt != null; }
    public void markRead(Instant when) { if (readAt == null) { this.readAt = when; } }

    public Long getId() { return id; }
    public User getRecipient() { return recipient; }
    public Task getTask() { return task; }
    public NotificationType getType() { return type; }
    public String getMessage() { return message; }
    public Instant getReadAt() { return readAt; }
    public Instant getCreatedAt() { return createdAt; }
}
