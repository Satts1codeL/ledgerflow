package com.ledgerflow.workspace;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for adding an existing registered user to a workspace.
 */
public record AddWorkspaceMemberRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid email address")
        @Size(max = 255, message = "email must not exceed 255 characters")
        String email,

        @NotNull(message = "role is required")
        WorkspaceRole role
) {
    public AddWorkspaceMemberRequest {
        if (email != null) {
            email = email.trim();
        }
    }
}
