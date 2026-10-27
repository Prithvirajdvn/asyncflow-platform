package com.asyncflow.security;

/**
 * Tells the rest of the application who is calling. Controllers and services depend only on this
 * interface, so Milestone 4 can replace the temporary implementation with JWT authentication
 * without touching them.
 */
public interface CurrentUserProvider {

    /** @return the ID of the authenticated user; throws a 401 ApiException if there is none */
    Long currentUserId();
}
