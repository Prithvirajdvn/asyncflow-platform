package com.asyncflow.comment.dto;

import com.asyncflow.comment.entity.TaskComment;
import com.asyncflow.user.dto.UserSummary;
import java.time.Instant;

public record CommentResponse(Long id, Long taskId, UserSummary author, String body, Instant createdAt) {

    public static CommentResponse from(TaskComment comment) {
        return new CommentResponse(comment.getId(), comment.getTask().getId(),
                UserSummary.from(comment.getAuthor()), comment.getBody(), comment.getCreatedAt());
    }
}
