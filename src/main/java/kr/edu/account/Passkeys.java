package kr.edu.account;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import kr.edu.common.Input;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcOperations;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.webauthn.api.AuthenticatorAssertionResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorAttestationResponse;
import org.springframework.security.web.webauthn.api.AuthenticatorSelectionCriteria;
import org.springframework.security.web.webauthn.api.PublicKeyCredential;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialCreationOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRequestOptions;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity;
import org.springframework.security.web.webauthn.api.ResidentKeyRequirement;
import org.springframework.security.web.webauthn.api.UserVerificationRequirement;
import org.springframework.security.web.webauthn.jackson.WebauthnJackson2Module;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialCreationOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutablePublicKeyCredentialRequestOptionsRequest;
import org.springframework.security.web.webauthn.management.ImmutableRelyingPartyRegistrationRequest;
import org.springframework.security.web.webauthn.management.JdbcPublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.JdbcUserCredentialRepository;
import org.springframework.security.web.webauthn.management.RelyingPartyAuthenticationRequest;
import org.springframework.security.web.webauthn.management.RelyingPartyPublicKey;
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Passkeys {
    private static final Duration TIMEOUT = Duration.ofMinutes(2);
    private static final String REGISTRATION = Passkeys.class.getName() + ".registration";
    private static final String LOGIN = Passkeys.class.getName() + ".login";
    private static final int MAX_CREDENTIALS = 10;
    private static final int MAX_PAYLOAD = 65536;

    private final JdbcOperations db;
    private final JdbcPublicKeyCredentialUserEntityRepository users;
    private final JdbcUserCredentialRepository credentials;
    private final Origin origin;
    private final Webauthn4JRelyingPartyOperations relyingParty;
    private final HttpSessionSecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final TransactionTemplate transactions;
    private final AccountService accounts;
    private final RememberedLogin rememberedLogin;
    private final PasswordEncoder passwords;
    private final ObjectMapper json;
    private final Clock clock;

    Passkeys(JdbcOperations db, PlatformTransactionManager transactionManager, AccountService accounts,
             PasswordEncoder passwords, ObjectMapper json, Clock clock, RememberedLogin rememberedLogin,
             @Value("${edu.security.passkey-origin:}") String origin) {
        this.db = db;
        this.users = new JdbcPublicKeyCredentialUserEntityRepository(db);
        this.credentials = new JdbcUserCredentialRepository(db);
        this.transactions = new TransactionTemplate(transactionManager);
        this.accounts = accounts;
        this.rememberedLogin = rememberedLogin;
        this.passwords = passwords;
        this.json = json.copy().registerModule(new WebauthnJackson2Module());
        this.clock = clock;
        this.origin = origin.isBlank() ? null : Origin.parse(origin.strip());
        this.relyingParty = this.origin == null ? null : relyingParty(this.origin);
    }

    private Webauthn4JRelyingPartyOperations relyingParty(Origin origin) {
        var rp = PublicKeyCredentialRpEntity.builder().id(origin.host()).name("아빠니아 APANIA").build();
        var operations = new Webauthn4JRelyingPartyOperations(users, credentials, rp, Set.of(origin.url()));
        operations.setCustomizeRequestOptions(options -> options.timeout(TIMEOUT)
            .userVerification(UserVerificationRequirement.REQUIRED));
        operations.setCustomizeCreationOptions(options -> options.timeout(TIMEOUT)
            .authenticatorSelection(AuthenticatorSelectionCriteria.builder().residentKey(ResidentKeyRequirement.REQUIRED)
                .userVerification(UserVerificationRequirement.REQUIRED).build()));
        return operations;
    }

    boolean enabled(HttpServletRequest request) {
        return origin != null && request.isSecure() && origin.host().equalsIgnoreCase(request.getServerName())
            && request.getServerPort() == origin.port();
    }

    List<String> registered(Account account) {
        var user = users.findByUsername(passkeyUser(account));
        if (user == null) return List.of();
        return credentials.findByUserId(user.getId()).stream()
            .map(record -> record.getCredentialId().toBase64UrlString()).toList();
    }

    @PostMapping("/settings/passkeys/register/options")
    JsonNode registrationOptions(Authentication authentication, HttpServletRequest request, @RequestParam String password) {
        requireEnabled(request);
        Account account = accounts.get(AccountView.id(authentication));
        Input.require(password.length() <= 128 && passwords.matches(password, account.passwordHash), "현재 비밀번호를 확인해 주세요.");
        Input.require(registered(account).size() < MAX_CREDENTIALS, "패스키는 최대 10개까지 등록할 수 있습니다.");
        var user = UsernamePasswordAuthenticationToken.authenticated(passkeyUser(account), null, authentication.getAuthorities());
        var options = relyingParty.createPublicKeyCredentialCreationOptions(new ImmutablePublicKeyCredentialCreationOptionsRequest(user));
        remember(request, REGISTRATION, options);
        return json.valueToTree(options);
    }

    @PostMapping("/settings/passkeys/register")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void register(Authentication authentication, HttpServletRequest request) throws IOException {
        requireEnabled(request);
        var options = consume(request, REGISTRATION, PublicKeyCredentialCreationOptions.class);
        Account account = accounts.get(AccountView.id(authentication));
        if (!options.getUser().getName().equals(passkeyUser(account))) throw rejected();
        var credential = read(request, new TypeReference<PublicKeyCredential<AuthenticatorAttestationResponse>>() {});
        verify(() -> transactions.execute(status -> {
            db.queryForList("SELECT id FROM user_entities WHERE id=? FOR UPDATE", options.getUser().getId().toBase64UrlString());
            if (registered(account).size() >= MAX_CREDENTIALS) throw rejected();
            return relyingParty.registerCredential(new ImmutableRelyingPartyRegistrationRequest(options,
                new RelyingPartyPublicKey(credential, "기기 패스키")));
        }));
    }

    @PostMapping("/settings/passkeys/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(Authentication authentication, HttpServletRequest request, @RequestParam String credential) {
        requireEnabled(request);
        Account account = accounts.get(AccountView.id(authentication));
        Input.require(credential.matches("[A-Za-z0-9_-]{1,1400}"), "등록된 패스키를 확인해 주세요.");
        db.update("""
            DELETE FROM user_credentials WHERE credential_id=? AND user_entity_user_id IN
            (SELECT id FROM user_entities WHERE name=?)
            """, credential, passkeyUser(account));
    }

    @PostMapping("/login/passkey/options")
    JsonNode loginOptions(HttpServletRequest request) {
        requireEnabled(request);
        var options = relyingParty.createCredentialRequestOptions(new ImmutablePublicKeyCredentialRequestOptionsRequest(null));
        remember(request, LOGIN, options);
        return json.valueToTree(options);
    }

    @PostMapping("/login/passkey")
    Map<String, String> login(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireEnabled(request);
        var options = consume(request, LOGIN, PublicKeyCredentialRequestOptions.class);
        var credential = read(request, new TypeReference<PublicKeyCredential<AuthenticatorAssertionResponse>>() {});
        var user = verify(() -> transactions.execute(status -> {
            var rows = db.queryForList("SELECT user_entity_user_id FROM user_credentials WHERE credential_id=? FOR UPDATE",
                credential.getRawId().toBase64UrlString());
            if (rows.isEmpty() || credential.getResponse().getUserHandle() == null
                    || !credential.getResponse().getUserHandle().toBase64UrlString().equals(rows.get(0).get("user_entity_user_id"))) {
                throw rejected();
            }
            return relyingParty.authenticate(new RelyingPartyAuthenticationRequest(options, credential));
        }));
        long id = Long.parseLong(user.getName().split(":", 2)[0]);
        Account account = accounts.find(id).filter(a -> a.enabled && passkeyUser(a).equals(user.getName()))
            .orElseThrow(Passkeys::rejected);
        var principal = new AccountService.SignedIn(account);
        principal.eraseCredentials();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        request.getSession().invalidate();
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, request, response);
        rememberedLogin.loginSuccess(request, response, context.getAuthentication());
        return Map.of("redirect", request.getContextPath() + "/");
    }

    private void requireEnabled(HttpServletRequest request) {
        if (!enabled(request)) throw Input.missing();
    }

    private void remember(HttpServletRequest request, String key, Object options) {
        request.getSession().setAttribute(key, new Challenge(options, clock.instant().plus(TIMEOUT), new AtomicBoolean()));
    }

    private <T> T consume(HttpServletRequest request, String key, Class<T> type) {
        var session = request.getSession(false);
        if (session == null || !(session.getAttribute(key) instanceof Challenge challenge)
                || !clock.instant().isBefore(challenge.expires()) || !challenge.used().compareAndSet(false, true)) {
            throw rejected();
        }
        return type.cast(challenge.options());
    }

    private <T> T read(HttpServletRequest request, TypeReference<T> type) throws IOException {
        byte[] body = request.getInputStream().readNBytes(MAX_PAYLOAD + 1);
        if (body.length > MAX_PAYLOAD) throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE);
        try {
            T credential = json.readValue(body, type);
            if (credential == null) throw rejected();
            return credential;
        } catch (com.fasterxml.jackson.core.JsonProcessingException ex) {
            throw rejected();
        }
    }

    private static <T> T verify(java.util.function.Supplier<T> action) {
        try {
            return action.get();
        } catch (DataAccessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw rejected();
        }
    }

    private static String passkeyUser(Account account) {
        return account.id + ":" + account.authVersion;
    }

    private static ResponseStatusException rejected() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "패스키를 확인할 수 없습니다.");
    }

    private record Challenge(Object options, Instant expires, AtomicBoolean used) { }

    private record Origin(String host, int port) {
        static Origin parse(String value) {
            URI uri = URI.create(value);
            String host = uri.getHost();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null || host.contains(":")
                    || host.matches("[0-9.]+") || host.endsWith(".")
                    || !Set.of("", "/").contains(uri.getRawPath()) || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
                throw new IllegalArgumentException("edu.security.passkey-origin에는 도메인 기반 HTTPS 주소를 입력해 주세요.");
            }
            return new Origin(host.toLowerCase(Locale.ROOT), uri.getPort() < 0 ? 443 : uri.getPort());
        }

        String url() { return "https://" + host + (port == 443 ? "" : ":" + port); }
    }
}
