package com.asyncflow.user.service;

import com.asyncflow.common.web.PageResponse;
import com.asyncflow.user.dto.UserResponse;
import com.asyncflow.user.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> listAll(Pageable pageable) {
        return PageResponse.from(users.findAll(pageable).map(UserResponse::from));
    }
}
