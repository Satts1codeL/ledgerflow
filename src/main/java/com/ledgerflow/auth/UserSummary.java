package com.ledgerflow.auth;

import java.util.UUID;

/**
 * Public user profile summary returned in authentication responses.
 */
public record UserSummary(
        UUID id,
        String email,
        String fullName
) {
    public static UserSummary from(UserEntity user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getFullName());
    }
}
