package com.asyncflow.project.controller;

import com.asyncflow.project.dto.AddMemberRequest;
import com.asyncflow.project.dto.MemberResponse;
import com.asyncflow.project.dto.UpdateMemberRoleRequest;
import com.asyncflow.project.service.ProjectMemberService;
import com.asyncflow.security.CurrentUserProvider;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/members")
public class ProjectMemberController {

    private final ProjectMemberService memberService;
    private final CurrentUserProvider currentUser;

    public ProjectMemberController(ProjectMemberService memberService, CurrentUserProvider currentUser) {
        this.memberService = memberService;
        this.currentUser = currentUser;
    }

    @GetMapping
    public List<MemberResponse> list(@PathVariable Long projectId) {
        return memberService.list(currentUser.currentUserId(), projectId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public MemberResponse add(@PathVariable Long projectId, @Valid @RequestBody AddMemberRequest request) {
        return memberService.add(currentUser.currentUserId(), projectId, request);
    }

    @PatchMapping("/{userId}")
    public MemberResponse changeRole(@PathVariable Long projectId, @PathVariable Long userId,
                                     @Valid @RequestBody UpdateMemberRoleRequest request) {
        return memberService.changeRole(currentUser.currentUserId(), projectId, userId, request);
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable Long projectId, @PathVariable Long userId) {
        memberService.remove(currentUser.currentUserId(), projectId, userId);
    }
}
