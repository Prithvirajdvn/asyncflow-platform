package com.asyncflow.security;

import com.asyncflow.common.exception.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** The caller is the user whose id is the "sub" claim of the already-validated JWT. */
@Component
public class JwtCurrentUserProvider implements CurrentUserProvider {

    @Override
    public Long currentUserId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token) {
            try {
                return Long.valueOf(token.getToken().getSubject());
            } catch (NumberFormatException e) {
                throw ApiException.unauthorized("Invalid token subject");
            }
        }
        throw ApiException.unauthorized("Authentication required");
    }
}
