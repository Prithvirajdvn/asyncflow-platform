package com.asyncflow.user.dto;

import com.asyncflow.user.entity.User;

/** Minimal public view of a user (never includes email or password hash). */
public record UserSummary(Long id, String username) {

    public static UserSummary from(User user) {
        return user == null ? null : new UserSummary(user.getId(), user.getUsername());
    }
}
