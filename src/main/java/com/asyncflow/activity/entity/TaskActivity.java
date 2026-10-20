package com.asyncflow.activity.entity;

import com.asyncflow.project.entity.Project;
import com.asyncflow.task.entity.Task;
import com.asyncflow.user.entity.User;
import jakarta.persistence.*;
import java.time.Instant;

/** Append-only audit record: who did what, to which task/project, and when. */
@Entity
@Table(name = "task_activity")
public class TaskActivity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "project_id", nullable = false)
    private Project project;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "actor_id", nullable = false)
    private User actor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ActivityAction action;

    @Column(length = 500)
    private String details;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TaskActivity() { }

    public TaskActivity(Project project, Task task, User actor, ActivityAction action, String details) {
        this.project = project;
        this.task = task;
        this.actor = actor;
        this.action = action;
        this.details = details;
    }

    @PrePersist
    protected void onCreate() { this.createdAt = Instant.now(); }

    public Long getId() { return id; }
    public Project getProject() { return project; }
    public Task getTask() { return task; }
    public User getActor() { return actor; }
    public ActivityAction getAction() { return action; }
    public String getDetails() { return details; }
    public Instant getCreatedAt() { return createdAt; }
}
