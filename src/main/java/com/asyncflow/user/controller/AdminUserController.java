package com.asyncflow.user.controller;

import com.asyncflow.common.web.PageRequests;
import com.asyncflow.common.web.PageResponse;
import com.asyncflow.user.dto.UserResponse;
import com.asyncflow.user.service.UserService;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Global-ADMIN-only endpoints. SecurityConfig requires the ADMIN role for everything under /api/v1/admin. */
@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {

    private static final Set<String> SORT_FIELDS = Set.of("createdAt", "username", "email");

    private final UserService userService;

    public AdminUserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping
    public PageResponse<UserResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt,desc") String sort) {
        return userService.listAll(PageRequests.of(page, size, sort, SORT_FIELDS));
    }
}
