package com.asyncflow.project.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** PATCH body: any field left out (null) is not changed. */
public record UpdateProjectRequest(
        @Size(max = 150) @Pattern(regexp = ".*\\S.*", message = "must not be blank") String name,
        @Size(max = 5000) String description) { }
