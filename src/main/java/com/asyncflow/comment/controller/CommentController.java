package com.asyncflow.comment.controller;

import com.asyncflow.comment.dto.CommentResponse;
import com.asyncflow.comment.dto.CreateCommentRequest;
import com.asyncflow.comment.service.CommentService;
import com.asyncflow.common.web.PageRequests;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.security.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tasks/{taskId}/comments")
public class CommentController {

    private final CommentService commentService;
    private final CurrentUserProvider currentUser;

    public CommentController(CommentService commentService, CurrentUserProvider currentUser) {
        this.commentService = commentService;
        this.currentUser = currentUser;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse add(@PathVariable Long taskId, @Valid @RequestBody CreateCommentRequest request) {
        return commentService.add(currentUser.currentUserId(), taskId, request);
    }

    /** Oldest first, like a conversation. */
    @GetMapping
    public PageResponse<CommentResponse> list(@PathVariable Long taskId,
                                              @RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return commentService.list(currentUser.currentUserId(), taskId,
                PageRequests.of(page, size, "createdAt,asc", Set.of("createdAt")));
    }
}
