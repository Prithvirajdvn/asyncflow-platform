package com.asyncflow.comment.service;

import com.asyncflow.activity.entity.ActivityAction;
import com.asyncflow.activity.service.ActivityService;
import com.asyncflow.comment.dto.CommentResponse;
import com.asyncflow.comment.dto.CreateCommentRequest;
import com.asyncflow.comment.entity.TaskComment;
import com.asyncflow.comment.repository.TaskCommentRepository;
import com.asyncflow.common.text.Texts;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.notification.service.NotificationService;
import com.asyncflow.task.service.TaskAccessService;
import com.asyncflow.user.entity.User;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Any member of a task's project, including VIEWERs, may read and write comments. Comments are not editable. */
@Service
public class CommentService {

    private static final int ACTIVITY_PREVIEW_LENGTH = 100;

    private final TaskCommentRepository comments;
    private final TaskAccessService taskAccess;
    private final ActivityService activity;
    private final NotificationService notifications;

    public CommentService(TaskCommentRepository comments, TaskAccessService taskAccess,
                          ActivityService activity, NotificationService notifications) {
        this.comments = comments;
        this.taskAccess = taskAccess;
        this.activity = activity;
        this.notifications = notifications;
    }

    @Transactional
    public CommentResponse add(Long userId, Long taskId, CreateCommentRequest request) {
        TaskAccessService.TaskAccess found = taskAccess.require(taskId, userId);
        User author = found.member().getUser();
        TaskComment comment = new TaskComment(found.task(), author, request.body().trim());
        comments.save(comment);
        activity.record(found.task(), author, ActivityAction.COMMENT_ADDED,
                Texts.truncate(comment.getBody(), ACTIVITY_PREVIEW_LENGTH));
        notifications.commentAdded(found.task(), author);
        return CommentResponse.from(comment);
    }

    @Transactional(readOnly = true)
    public PageResponse<CommentResponse> list(Long userId, Long taskId, Pageable pageable) {
        taskAccess.require(taskId, userId);
        return PageResponse.from(comments.findByTaskId(taskId, pageable).map(CommentResponse::from));
    }
}
