package com.asyncflow.activity.controller;

import com.asyncflow.activity.dto.ActivityResponse;
import com.asyncflow.activity.service.ActivityService;
import com.asyncflow.common.web.PageRequests;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.security.CurrentUserProvider;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tasks/{taskId}/activity")
public class ActivityController {

    private final ActivityService activityService;
    private final CurrentUserProvider currentUser;

    public ActivityController(ActivityService activityService, CurrentUserProvider currentUser) {
        this.activityService = activityService;
        this.currentUser = currentUser;
    }

    /** Newest first. */
    @GetMapping
    public PageResponse<ActivityResponse> list(@PathVariable Long taskId,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "20") int size) {
        return activityService.list(currentUser.currentUserId(), taskId,
                PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt")));
    }
}
