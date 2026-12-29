package kr.edu.account;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.password.Pbkdf2PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.web.filter.OncePerRequestFilter;

@Configuration
class WebSecurity {
    private static final Logger log = LoggerFactory.getLogger(WebSecurity.class);

    @Bean
    PasswordEncoder passwordEncoder() {
        return Pbkdf2PasswordEncoder.defaultsForSpringSecurity_v5_8();
    }

    @Bean
    RequestLimits requestLimits() {
        return new RequestLimits();
    }

    @Bean
    SecurityFilterChain web(HttpSecurity http, AccountService accounts, MenuAccess menus, RequestLimits limits, UserActivity activity,
                            RememberedLogin rememberedLogin,
                            @Value("${edu.security.require-https:false}") boolean requireHttps,
                            @Value("${server.port:8080}") int serverPort) throws Exception {
        if (requireHttps) {
            http.portMapper(ports -> {
                ports.http(80).mapsTo(443);
                ports.http(8080).mapsTo(8443);
                if (serverPort > 0 && serverPort != 80 && serverPort != 8080) {
                    ports.http(serverPort).mapsTo(443);
                }
            });
            http.redirectToHttps(https -> https.requestMatchers(request -> !request.isSecure()));
        }
        http.authorizeHttpRequests(auth -> {
            auth.requestMatchers("/login", "/login/passkey", "/login/passkey/options", "/register", "/recover/**", "/error",
                "/assets/**").permitAll();
            for (var menu : MenuAccess.Menu.values()) {
                auth.requestMatchers(menu.patterns()).access((authentication, context) -> {
                    var user = authentication.get();
                    return new AuthorizationDecision(user.isAuthenticated()
                        && user.getPrincipal() instanceof AccountService.SignedIn signedIn
                        && menus.allows(Long.parseLong(signedIn.getUsername()), signedIn.role, menu));
                });
            }
            auth.requestMatchers("/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated();
        })
            .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/", true).permitAll())
            .rememberMe(remember -> remember.key(rememberedLogin.getKey()).rememberMeServices(rememberedLogin))
            .logout(logout -> logout.addLogoutHandler((request, response, authentication) -> {
                var delegation = DelegatedLogin.delegation(authentication);
                if (delegation != null) {
                    long target = AccountView.id(authentication);
                    try {
                        activity.delegated(delegation.adminId(), target, ActivityRoutes.Section.ACCOUNTS, "대리 접속 로그아웃", null);
                    } catch (DataAccessException failure) {
                        log.error("대리 접속 로그아웃 (관리자 #{}, 대리 계정 #{})", delegation.adminId(), target, failure);
                    }
                }
            }).logoutSuccessUrl("/login?logout"))
            .headers(headers -> headers.addHeaderWriter((request, response) -> {
                response.setHeader("Referrer-Policy", ReferrerPolicy.NO_REFERRER.getPolicy());
                response.setHeader("Permissions-Policy", "camera=(), microphone=(), geolocation=()");
                response.setHeader("Content-Security-Policy", "default-src 'self'; script-src 'self'; style-src 'self'; "
                    + "object-src 'none'; base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
            }));
        http.addFilterBefore(new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws ServletException, IOException {
                String path = request.getServletPath();
                if ("POST".equals(request.getMethod())) {
                    boolean login = path.equals("/login");
                    boolean limitedForm = login || path.equals("/register") || path.startsWith("/recover/")
                        || path.startsWith("/login/passkey") || path.startsWith("/settings/passkeys/");
                    if (limitedForm && !limits.take(path + ":" + request.getRemoteAddr(),
                            login ? 30 : 20, Duration.ofMinutes(10))) {
                        response.sendError(429);
                        return;
                    }
                    if (login) {
                        String password = request.getParameter("password");
                        if (password != null && password.length() > 128) {
                            response.sendError(400);
                            return;
                        }
                    }
                }
                var authentication = SecurityContextHolder.getContext().getAuthentication();
                boolean asset = path.startsWith("/assets/");
                if (!asset && authentication != null && authentication.isAuthenticated()
                        && !(authentication instanceof AnonymousAuthenticationToken)) {
                    var delegation = DelegatedLogin.delegation(authentication);
                    boolean active = accounts.find(AccountView.id(authentication))
                        .filter(account -> active(authentication.getPrincipal(), account)).isPresent();
                    if (!active || delegation != null && DelegatedLogin.authorizedAdmin(accounts, menus, delegation).isEmpty()) {
                        var session = request.getSession(false);
                        if (session != null) {
                            session.invalidate();
                        }
                        SecurityContextHolder.clearContext();
                        response.sendRedirect(request.getContextPath() + "/login");
                        return;
                    }
                    if (delegation != null && restrictedDuringDelegation(request.getMethod(), path)) {
                        response.sendError(HttpServletResponse.SC_FORBIDDEN, "관리자로 돌아간 뒤 이용해 주세요.");
                        return;
                    }
                }
                chain.doFilter(request, response);
            }
        }, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static boolean restrictedDuringDelegation(String method, String path) {
        if (path.matches("/(learn|tutor|reports|studio)(/.*)?")) return true;
        if (method.equals("GET") || method.equals("HEAD")) return false;
        return path.startsWith("/admin/") || path.startsWith("/settings/") || path.startsWith("/login")
            || path.equals("/register") || path.startsWith("/recover/");
    }

    private static boolean active(Object principal, Account account) {
        return account.enabled && principal instanceof AccountService.SignedIn user
            && user.version == account.authVersion;
    }

    static final class RequestLimits {
        private final Map<String, Window> windows = new HashMap<>();

        synchronized boolean take(String key, int limit, Duration duration) {
            long now = System.nanoTime();
            Window window = windows.get(key);
            if (window == null || now >= window.endsAt) {
                if (windows.size() >= 8192) {
                    windows.entrySet().removeIf(e -> now >= e.getValue().endsAt);
                    if (windows.size() >= 8192 && window == null) {
                        return false;
                    }
                }
                window = new Window(now + duration.toNanos());
                windows.put(key, window);
            }
            return ++window.count <= limit;
        }

        private static final class Window {
            final long endsAt;
            int count;
            Window(long endsAt) { this.endsAt = endsAt; }
        }
    }
}
