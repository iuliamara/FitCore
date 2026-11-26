package com.fitcore.security;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fitcore.model.User;
import java.io.Serializable;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public final class FitCorePrincipal implements UserDetails, CredentialsContainer, Serializable {
    private final Long id;
    private final String email;
    private final String role;
    private String password;
    private final boolean enabled;

    public FitCorePrincipal(User user) {
        id = user.getId(); email = user.getEmail(); role = user.getRol();
        password = user.getParola();
        enabled = "BCRYPT".equals(user.getPasswordEncoding()) && !user.isPasswordResetRequired();
    }
    public Long getId() { return id; }
    @Override public String getUsername() { return email; }
    @Override @JsonIgnore public String getPassword() { return password; }
    @Override public void eraseCredentials() { password = null; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role));
    }
    @Override public boolean isEnabled() { return enabled; }
    @Override public boolean isAccountNonExpired() { return true; }
    @Override public boolean isAccountNonLocked() { return true; }
    @Override public boolean isCredentialsNonExpired() { return true; }
}
