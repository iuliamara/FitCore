package com.fitcore.controller;

import com.fitcore.dto.account.*;
import com.fitcore.security.FitCorePrincipal;
import com.fitcore.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication(type = org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication.Type.SERVLET)
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService accounts;
    private final AuthenticationManager authentication;
    private final SessionAuthenticationStrategy sessions;
    private final HttpSessionSecurityContextRepository contexts;
    public AuthController(AuthService accounts, AuthenticationManager authentication,
            SessionAuthenticationStrategy sessions, HttpSessionSecurityContextRepository contexts) {
        this.accounts = accounts; this.authentication = authentication; this.sessions = sessions; this.contexts = contexts;
    }
    @GetMapping("/csrf")
    public Map<String, String> csrf(CsrfToken token) {
        return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
    }
    @PostMapping("/login")
    public AccountResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        return authenticate(body.getEmail(), body.getPassword(), request, response);
    }
    @PostMapping("/signup")
    public ResponseEntity<AccountResponse> signup(@Valid @RequestBody RegistrationRequest body,
            HttpServletRequest request, HttpServletResponse response) {
        accounts.register(body);
        return ResponseEntity.status(201).body(authenticate(body.getEmail(), body.getPassword(), request, response));
    }
    @GetMapping("/me")
    public AccountResponse me(@AuthenticationPrincipal FitCorePrincipal principal) {
        return accounts.current(principal.getId());
    }
    @PutMapping("/update-profile")
    public AccountResponse profile(@AuthenticationPrincipal FitCorePrincipal principal,
            @Valid @RequestBody ProfileRequest body) {
        return accounts.updateProfile(principal.getId(), body);
    }
    private AccountResponse authenticate(String email, String password, HttpServletRequest request,
            HttpServletResponse response) {
        var authenticated = authentication.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(email, password));
        sessions.onAuthentication(authenticated, request, response);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authenticated); SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        return accounts.current(((FitCorePrincipal) authenticated.getPrincipal()).getId());
    }
}
