package com.ledgerflow.auth;

import com.ledgerflow.common.exception.UnauthorizedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Extracts the authenticated user's {@link UUID} from Spring Security's {@link Jwt} principal.
 */
@Component
public class CurrentUser {

    public UUID extractUserId(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new UnauthorizedException("Invalid authentication token");
        }
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException ex) {
            throw new UnauthorizedException("Invalid authentication token", ex);
        }
    }

    public UUID extractUserId(Authentication authentication) {
        if (authentication == null || !(authentication.getPrincipal() instanceof Jwt jwt)) {
            throw new UnauthorizedException("Authentication is required");
        }
        return extractUserId(jwt);
    }

    public UUID requireUserId() {
        return extractUserId(SecurityContextHolder.getContext().getAuthentication());
    }
}
