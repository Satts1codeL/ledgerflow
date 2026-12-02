package com.ledgerflow.auth;

/**
 * Authentication response containing the issued Bearer JWT and user profile.
 */
public record AuthResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        UserSummary user
) {
}
