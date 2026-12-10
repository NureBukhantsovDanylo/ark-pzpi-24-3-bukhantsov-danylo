package com.nure.rehabequipment.shared;

import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Set;
import java.util.UUID;

public record People(long id, boolean device, UUID sessionId, Set<String> permissions) {
    public static People current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof People actor))
            throw ApiException.unauthenticated();
        return actor;
    }

    public static People require(String permission) {
        var actor = current();
        if (actor.device || !actor.permissions.contains(permission)) throw ApiException.denied();
        return actor;
    }

    public void own(long staffId) {
        if (device || (id != staffId && !permissions.contains("records.all")))
            throw ApiException.denied();
    }

    public String source() {
        return (device ? "module:" : "staff:") + id;
    }
}
