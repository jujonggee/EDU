package kr.edu.account;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;
import java.util.regex.Pattern;
import kr.edu.common.Crypto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.rememberme.AbstractRememberMeServices;
import org.springframework.security.web.authentication.rememberme.InvalidCookieException;
import org.springframework.stereotype.Component;

@Component
class RememberedLogin extends AbstractRememberMeServices {
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final AccountService accounts;
    private final JdbcClient db;
    private final Crypto crypto;
    private final Clock clock;

    RememberedLogin(AccountService accounts, JdbcClient db, Crypto crypto, Clock clock) {
        super(UUID.randomUUID().toString(), accounts);
        this.accounts = accounts;
        this.db = db;
        this.crypto = crypto;
        this.clock = clock;
        setCookieName("EDU_REMEMBER_ME");
        setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
    }

    @Override
    public void loginSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        boolean hadCookie = revoke(request);
        if (hadCookie && !rememberMeRequested(request, getParameter())) {
            cancelCookie(request, response);
        }
        super.loginSuccess(request, response, authentication);
    }

    @Override
    protected void onLoginSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        var user = (AccountService.SignedIn) authentication.getPrincipal();
        String token = Crypto.randomPassword();
        int lifetime = getTokenValiditySeconds();
        db.sql("INSERT INTO tb_remembered_login(token_key,account_id,auth_version,expires_at) VALUES (?,?,?,?)")
            .params(tokenKey(token), Long.parseLong(user.getUsername()), user.version, LocalDateTime.now(clock).plusSeconds(lifetime))
            .update();
        setCookie(new String[] { token }, lifetime, request, response);
    }

    @Override
    protected UserDetails processAutoLoginCookie(String[] cookieTokens, HttpServletRequest request, HttpServletResponse response) {
        if (cookieTokens.length != 1 || !TOKEN.matcher(cookieTokens[0]).matches()) {
            throw new InvalidCookieException("Invalid remembered login");
        }
        var user = db.sql("""
            SELECT account_id,auth_version FROM tb_remembered_login WHERE token_key=? AND expires_at>?
            """).params(tokenKey(cookieTokens[0]), LocalDateTime.now(clock))
            .query((rs, row) -> new SavedLogin(rs.getLong("account_id"), rs.getLong("auth_version"))).optional()
            .flatMap(saved -> accounts.find(saved.accountId())
                .filter(account -> account.enabled && account.authVersion == saved.authVersion()))
            .map(AccountService.SignedIn::new)
            .orElseThrow(() -> new InvalidCookieException("Invalid remembered login"));
        user.eraseCredentials();
        return user;
    }

    @Override
    public void logout(HttpServletRequest request, HttpServletResponse response, Authentication authentication) {
        revoke(request);
        super.logout(request, response, authentication);
    }

    private boolean revoke(HttpServletRequest request) {
        String cookie = extractRememberMeCookie(request);
        if (cookie == null) return false;
        String[] tokens;
        try {
            tokens = decodeCookie(cookie);
        } catch (InvalidCookieException e) {
            return true;
        }
        if (tokens.length == 1 && TOKEN.matcher(tokens[0]).matches()) {
            db.sql("DELETE FROM tb_remembered_login WHERE token_key=?").param(tokenKey(tokens[0])).update();
        }
        return true;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    void deleteExpired() {
        db.sql("DELETE FROM tb_remembered_login WHERE expires_at<=?").param(LocalDateTime.now(clock)).update();
    }

    private String tokenKey(String token) {
        return crypto.lookup("remembered-login", token);
    }

    private record SavedLogin(long accountId, long authVersion) { }
}
