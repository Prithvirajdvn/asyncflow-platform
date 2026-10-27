package com.asyncflow.user.dto;

import com.asyncflow.user.entity.Role;
import com.asyncflow.user.entity.User;
import java.time.Instant;

/** A user's profile. Never contains the password hash. */
public record UserResponse(Long id, String email, String username, Role role, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getUsername(), user.getRole(), user.getCreatedAt());
    }
}
