package com.asyncflow.auth.dto;

import com.asyncflow.user.dto.UserResponse;

/** Returned by login. Send accessToken as "Authorization: Bearer <accessToken>". expiresIn is in seconds. */
public record AuthResponse(String accessToken, String tokenType, long expiresIn, UserResponse user) { }
