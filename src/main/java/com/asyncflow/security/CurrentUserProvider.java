package com.asyncflow.security;

/**
 * Tells the rest of the application who is calling. Controllers and services depend only on this
 * interface, so how the caller is identified (a JWT from this application today, an OIDC provider such as
 * Keycloak or Entra ID later) can change without touching them.
 */
public interface CurrentUserProvider {

    /** @return the ID of the authenticated user; throws a 401 ApiException if there is none */
    Long currentUserId();
}
