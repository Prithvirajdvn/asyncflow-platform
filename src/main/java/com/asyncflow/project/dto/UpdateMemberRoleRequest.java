package com.asyncflow.project.dto;

import com.asyncflow.project.entity.ProjectRole;
import jakarta.validation.constraints.NotNull;

public record UpdateMemberRoleRequest(@NotNull ProjectRole role) { }
