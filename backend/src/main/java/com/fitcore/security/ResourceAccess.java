package com.fitcore.security;

import java.util.Objects;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component("access")
public class ResourceAccess {
    public Long currentId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !(auth.getPrincipal() instanceof FitCorePrincipal user)) {
            throw denied();
        }
        return user.getId();
    }
    public Long requireRole(String role) {
        Long id = currentId();
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_" + role))) throw denied();
        return id;
    }
    public boolean own(Long id) { return Objects.equals(currentId(), id); }
    public boolean hasRole(String role) {
        currentId();
        return SecurityContextHolder.getContext().getAuthentication().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_" + role));
    }
    public Long requireOwn(String role, Long owner) {
        Long id = requireRole(role);
        if (!Objects.equals(id, owner)) throw denied();
        return id;
    }
    public static AccessDeniedException denied() { return new AccessDeniedException("Forbidden"); }
    public void deny() { throw denied(); }
}
