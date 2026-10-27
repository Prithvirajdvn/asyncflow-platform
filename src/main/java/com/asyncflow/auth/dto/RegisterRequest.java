package com.asyncflow.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 3, max = 50)
        @Pattern(regexp = "[A-Za-z0-9._-]+", message = "may contain only letters, digits, '.', '_' and '-'") String username,
        @NotBlank @Size(min = 8, max = 72) String password) {

    /** Keeps the password out of logs if a request object is ever printed. */
    @Override
    public String toString() {
        return "RegisterRequest[email=" + email + ", username=" + username + ", password=***]";
    }
}
