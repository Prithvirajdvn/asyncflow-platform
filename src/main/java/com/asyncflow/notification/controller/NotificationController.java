package com.asyncflow.notification.controller;

import com.asyncflow.common.web.PageRequests;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.notification.dto.NotificationResponse;
import com.asyncflow.notification.dto.UnreadCountResponse;
import com.asyncflow.notification.service.NotificationService;
import com.asyncflow.security.CurrentUserProvider;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final CurrentUserProvider currentUser;

    public NotificationController(NotificationService notificationService, CurrentUserProvider currentUser) {
        this.notificationService = notificationService;
        this.currentUser = currentUser;
    }

    /** The caller's own notifications, newest first. */
    @GetMapping
    public PageResponse<NotificationResponse> list(@RequestParam(defaultValue = "false") boolean unreadOnly,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return notificationService.list(currentUser.currentUserId(), unreadOnly,
                PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt")));
    }

    @GetMapping("/unread-count")
    public UnreadCountResponse unreadCount() {
        return notificationService.unreadCount(currentUser.currentUserId());
    }

    @PatchMapping("/{notificationId}/read")
    public NotificationResponse markRead(@PathVariable Long notificationId) {
        return notificationService.markRead(currentUser.currentUserId(), notificationId);
    }
}
