package com.asyncflow.project.dto;

import com.asyncflow.project.entity.ProjectMember;
import com.asyncflow.project.entity.ProjectRole;
import java.time.Instant;

public record MemberResponse(Long userId, String username, String email, ProjectRole role, Instant joinedAt) {

    public static MemberResponse from(ProjectMember member) {
        return new MemberResponse(member.getUser().getId(), member.getUser().getUsername(),
                member.getUser().getEmail(), member.getRole(), member.getJoinedAt());
    }
}
