package com.atlas.assist.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

/**
 * Helper for reading the authenticated tenant ID from Spring Security's context.
 */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static UUID currentTenantId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UUID tenantId)) {
            throw new IllegalStateException("No authenticated tenant in current security context");
        }
        return tenantId;
    }
}
