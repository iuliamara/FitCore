package com.fitcore.security;

import com.fitcore.web.BillingRoutes;
import java.util.List;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.authentication.session.CompositeSessionAuthenticationStrategy;
import org.springframework.security.web.authentication.session.SessionAuthenticationStrategy;

@Configuration
@EnableMethodSecurity
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SecurityConfiguration {
    @Bean AuthenticationManager authenticationManager(DatabaseUserDetailsService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
    @Bean HttpSessionCsrfTokenRepository csrfRepository() { return new HttpSessionCsrfTokenRepository(); }
    @Bean HttpSessionSecurityContextRepository securityContextRepository() { return new HttpSessionSecurityContextRepository(); }
    @Bean SessionAuthenticationStrategy sessionAuthenticationStrategy(HttpSessionCsrfTokenRepository csrf) {
        return new CompositeSessionAuthenticationStrategy(List.of(
                new ChangeSessionIdAuthenticationStrategy(), new CsrfAuthenticationStrategy(csrf)));
    }
    @Bean SecurityFilterChain filterChain(HttpSecurity http, HttpSessionCsrfTokenRepository csrf,
            HttpSessionSecurityContextRepository contexts) throws Exception {
        var stripeWebhook = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, BillingRoutes.STRIPE_WEBHOOK);
        http.csrf(c -> c.csrfTokenRepository(csrf).ignoringRequestMatchers(stripeWebhook))
            .securityContext(c -> c.securityContextRepository(contexts).requireExplicitSave(true))
            .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .requestCache(c -> c.disable())
            .formLogin(c -> c.disable()).httpBasic(c -> c.disable())
            .exceptionHandling(c -> c
                .authenticationEntryPoint((req, res, ex) -> error(res, 401, "UNAUTHENTICATED"))
                .accessDeniedHandler((req, res, ex) -> error(res, 403,
                        ex instanceof CsrfException ? "CSRF_INVALID" : "ACCESS_DENIED")))
            .logout(c -> c.logoutUrl("/api/auth/logout").invalidateHttpSession(true).clearAuthentication(true)
                .deleteCookies("JSESSIONID").logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .authorizeHttpRequests(c -> c
                .requestMatchers(stripeWebhook).permitAll()
                .requestMatchers(HttpMethod.GET, "/api/abonamente/checkout/status").hasRole("CLIENT")
                .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/api/health/ready").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/signup", "/api/auth/logout").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/me").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/admin/users", "/api/admin/dashboard").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/abonamente/tipuri/events").hasAnyRole("ADMIN", "CLIENT")
                .requestMatchers(HttpMethod.GET, "/api/events").hasAnyRole("ADMIN", "CLIENT", "ANTRENOR")
                .requestMatchers(HttpMethod.PUT, "/api/auth/update-profile").hasRole("CLIENT")
                .requestMatchers(HttpMethod.GET, "/api/abonamente/tipuri", "/api/clase", "/api/utilizatori/antrenori").authenticated()
                .requestMatchers(HttpMethod.GET, "/api/abonamente/client/*/activ", "/api/abonamente/client/*/istoric",
                        "/api/abonamente/client/*/eligibilitate", "/api/rezervari/user/*",
                        "/api/colaborari/activ/*", "/api/colaborari/client/*/pending-trainers", "/api/plans/client/*/active").hasRole("CLIENT")
                .requestMatchers(HttpMethod.POST, "/api/abonamente/activeaza", "/api/rezervari", "/api/colaborari/solicita").hasRole("CLIENT")
                .requestMatchers(HttpMethod.POST, "/api/abonamente/local/acquire", "/api/abonamente/local/replace",
                        "/api/abonamente/local/renew", "/api/abonamente/local/end").hasRole("CLIENT")
                .requestMatchers(HttpMethod.POST, "/api/abonamente/checkout", "/api/abonamente/checkout/cancel",
                        "/api/abonamente/subscription/cancel").hasRole("CLIENT")
                .requestMatchers(HttpMethod.DELETE, "/api/rezervari/*").hasRole("CLIENT")
                .requestMatchers(HttpMethod.POST, "/api/abonamente", "/api/abonamente/*/stripe/provision").hasRole("ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/abonamente/*", "/api/abonamente/*/activeaza", "/api/abonamente/*/arhiveaza").hasRole("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/clase", "/api/plans").hasRole("ANTRENOR")
                .requestMatchers(HttpMethod.PUT, "/api/clase/*", "/api/colaborari/*/accept", "/api/colaborari/*/reject").hasRole("ANTRENOR")
                .requestMatchers(HttpMethod.DELETE, "/api/clase/*").hasRole("ANTRENOR")
                .requestMatchers(HttpMethod.GET, "/api/colaborari/trainer/*/pending", "/api/colaborari/trainer/*/accepted",
                        "/api/trainer/*/dashboard-stats", "/api/trainer/*/upcoming-classes", "/api/trainer/*/classes-today",
                        "/api/plans/trainer/*").hasRole("ANTRENOR")
                .anyRequest().denyAll());
        return http.build();
    }
    private static void error(HttpServletResponse response, int status, String code) throws java.io.IOException {
        response.setStatus(status); response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + code + "\"}");
    }
}
