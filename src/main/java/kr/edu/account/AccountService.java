package kr.edu.account;

import java.io.Serializable;
import java.time.Clock;
import java.time.LocalDateTime;
import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import kr.edu.common.Crypto;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import kr.edu.integration.Integrations;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AccountService implements UserDetailsService {
    private final AccountRepository accounts;
    private final Crypto crypto;
    private final PasswordEncoder encoder;
    private final JdbcClient db;
    private final Integrations integrations;
    private final Clock clock;

    AccountService(AccountRepository accounts, Crypto crypto, PasswordEncoder encoder, JdbcClient db,
                   Integrations integrations, Clock clock) {
        this.accounts = accounts;
        this.crypto = crypto;
        this.encoder = encoder;
        this.db = db;
        this.integrations = integrations;
        this.clock = clock;
    }

    @Bean
    ApplicationRunner initialAdmin(@Value("${edu.bootstrap.login:}") String login,
                                   @Value("${edu.bootstrap.password:}") String password,
                                   @Value("${edu.bootstrap.phone:}") String phone,
                                   PlatformTransactionManager transactions) {
        return args -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
            if (!login.isBlank() && !accounts.existsByRole(Account.Role.ADMIN)) {
                String id = validLogin(login);
                Account admin = accounts.findByLoginKey(crypto.lookup("login", id)).orElse(null);
                if (admin != null) {
                    throw new IllegalStateException("초기 관리자 로그인 ID가 이미 사용 중입니다.");
                }
                saveAccount(build(id, "관리자", Input.phone(phone), password, Account.Role.ADMIN, true));
            }
        });
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        Account account = byLogin(username).orElseThrow(() -> new UsernameNotFoundException("계정 확인 실패"));
        return new SignedIn(account);
    }

    static final class SignedIn extends User {
        final long version;
        final Account.Role role;
        final Delegation delegation;

        SignedIn(Account account) {
            this(account, null);
        }

        SignedIn(Account account, Delegation delegation) {
            super(Long.toString(account.id), account.passwordHash, account.enabled, true, true, true,
                AuthorityUtils.createAuthorityList("ROLE_" + account.role));
            version = account.authVersion;
            role = account.role;
            this.delegation = delegation;
        }
    }

    record Delegation(long adminId, long adminVersion) implements Serializable { }

    @Transactional
    void register(Input input) {
        String login = validLogin(input.get("login"));
        String invitation = input.text("invitation", 60);
        boolean invited = !invitation.isBlank();
        if (invited) {
            int consumed = db.sql("DELETE FROM tb_admin_invitation WHERE secret_key=? AND expires_at>?")
                .params(crypto.lookup("admin-invite", invitation), LocalDateTime.now(clock)).update();
            Input.require(consumed == 1, "관리자 초대 코드가 만료되었거나 올바르지 않습니다.");
        }
        saveAccount(build(login, input.required("name", 60), Input.phone(input.get("phone")),
            input.fields().getOrDefault("password", ""), invited ? Account.Role.ADMIN : Account.Role.TENANT, invited));
    }

    @Transactional
    String createInvitation(long admin, String password) {
        Account account = managedAccount(admin, admin);
        Input.require(password.length() <= 128 && encoder.matches(password, account.passwordHash),
            "현재 관리자 비밀번호를 확인해 주세요.");
        String invitation = Crypto.randomPassword();
        LocalDateTime now = LocalDateTime.now(clock);
        db.sql("DELETE FROM tb_admin_invitation WHERE issued_by=? OR expires_at<=?").params(admin, now).update();
        db.sql("INSERT INTO tb_admin_invitation(secret_key,issued_by,expires_at) VALUES(?,?,?)")
            .params(crypto.lookup("admin-invite", invitation), admin, now.plusHours(1)).update();
        return invitation;
    }

    @Transactional
    long createUser(long actor, Input input) {
        managedAccount(actor, actor);
        Account.Role role = formRole(input);
        String phone = Input.phone(input.get("phone"));
        String login = validLogin(input.get("login"));
        String password = input.fields().getOrDefault("password", "");
        ensureAvailableLogin(crypto.lookup("login", login));
        Account account = build(login, input.required("name", 60), phone, password, role, true);
        account.defaultGrade = defaultGrade(input, role, null);
        saveAccount(account);
        return account.id();
    }

    @Transactional
    void updateUser(long actor, long id, Input input) {
        Account account = managedAccount(actor, id);
        Account.Role role = formRole(input);
        Input.require(actor != id || role == Account.Role.ADMIN, "현재 로그인한 관리자 계정의 역할은 변경할 수 없습니다.");
        String phone = Input.phone(input.get("phone"));
        String login = validLogin(input.get("login"));
        String name = input.required("name", 60);
        String password = input.fields().getOrDefault("password", "");
        String loginKey = crypto.lookup("login", login);
        String phoneKey = crypto.lookup("phone", phone);
        boolean loginChanged = !account.loginKey.equals(loginKey);
        boolean phoneChanged = !account.phoneKey.equals(phoneKey);
        boolean roleChanged = account.role != role;
        account.defaultGrade = defaultGrade(input, role, account.defaultGrade);
        if (roleChanged) {
            db.sql("DELETE FROM tb_guardian WHERE student_id=? OR guardian_id=?").params(id,id).update();
            db.sql("DELETE FROM tb_account_permission_bundle WHERE account_id=?").param(id).update();
            db.sql("DELETE FROM tb_account_bundle_scope WHERE account_id=?").param(id).update();
        }
        boolean adminRemoved = roleChanged && account.role == Account.Role.ADMIN;

        if (loginChanged) {
            ensureAvailableLogin(loginKey);
            account.loginKey = loginKey;
            account.loginCipher = crypto.encrypt("login", login);
        }
        if (phoneChanged) {
            account.phoneKey = phoneKey;
            account.phoneCipher = crypto.encrypt("phone", phone);
        }
        if (!name.equals(name(account))) account.nameCipher = crypto.encrypt("name", name);
        if (!password.isEmpty()) {
            validatePassword(password);
            account.passwordHash = encoder.encode(password);
        }
        account.role = role;
        if (roleChanged && !role.managesGroups()) {
            db.sql("UPDATE tb_account SET management_group_id=NULL WHERE id=?").param(id).update();
        }
        if (adminRemoved || !password.isEmpty()) {
            db.sql("DELETE FROM tb_admin_invitation WHERE issued_by=?").param(id).update();
        }
        if (loginChanged || phoneChanged || roleChanged || !password.isEmpty()) revokeAccess(account);
    }

    @Transactional
    void deleteUser(long actor, long id) {
        Account account = managedAccount(actor, id);
        Input.require(actor != id, "현재 로그인한 관리자 계정은 삭제할 수 없습니다.");
        try {
            db.sql("DELETE FROM tb_admin_invitation WHERE issued_by=?").param(id).update();
            accounts.delete(account);
            accounts.flush();
        } catch (DataIntegrityViolationException e) {
            throw Input.bad("연결된 업무 기록이 있어 이 계정을 삭제할 수 없습니다. 로그인 권한을 차단해 주세요.");
        }
    }

    @Transactional
    void enabled(long actor, long id, boolean enabled) {
        Account account = managedAccount(actor, id);
        Input.require(id != actor, "현재 로그인한 관리자 계정의 로그인 권한은 변경할 수 없습니다.");
        account.enabled = enabled;
        if (!enabled) {
            revokeAccess(account);
            db.sql("DELETE FROM tb_admin_invitation WHERE issued_by=?").param(id).update();
        }
    }

    Account managedAccount(long actor, long id) {
        // Lock both rows in ID order so two administrators cannot concurrently revoke each other's access.
        db.sql("SELECT id FROM tb_account WHERE id IN (?,?) ORDER BY id FOR UPDATE")
            .params(actor, id).query(Long.class).list();
        Account admin = get(actor);
        if (admin.role != Account.Role.ADMIN || !admin.enabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return actor == id ? admin : get(id);
    }

    private void revokeAccess(Account account) {
        account.authVersion++;
        db.sql("UPDATE tb_recovery SET used=true WHERE account_id=? AND used=false").param(account.id).update();
    }

    private void saveAccount(Account account) {
        accounts.save(account);
    }

    private void ensureAvailableLogin(String loginKey) {
        Input.require(accounts.findByLoginKey(loginKey).isEmpty(), "이미 사용 중인 ID입니다.");
    }

    private static Account.Role formRole(Input input) {
        try {
            return Account.Role.valueOf(input.get("role"));
        } catch (IllegalArgumentException e) {
            throw Input.bad("사용자 역할을 선택해 주세요.");
        }
    }

    private static Integer defaultGrade(Input input, Account.Role role, Integer current) {
        if (role != Account.Role.TENANT) return null;
        if (!input.fields().containsKey("defaultGrade")) return current;
        String value = input.get("defaultGrade");
        return value.isEmpty() ? null : (int) Input.number(value, SchoolGrades.FIRST, SchoolGrades.LAST);
    }

    @Transactional
    void requestRecovery(Input input, String purpose, String sessionId) {
        String phone = Input.phone(input.get("phone"));
        String phoneKey = crypto.lookup("phone", phone);
        String sessionKey = crypto.lookup("session", sessionId);
        LocalDateTime now = LocalDateTime.now(clock);
        db.sql("UPDATE tb_recovery SET used=true WHERE session_key=? AND purpose=? AND used=false")
            .params(sessionKey, purpose).update();

        Optional<Account> account;
        if (purpose.equals("ID")) {
            List<Account> matches = accounts.findTop20ByPhoneKeyAndEnabledTrueAndRoleIn(phoneKey,
                List.of(Account.Role.values()));
            account = matches.stream().findFirst();
        } else {
            account = byLogin(input.get("login")).filter(a -> a.enabled && a.phoneKey.equals(phoneKey));
        }
        account.ifPresent(a -> {
            String pin = Crypto.pin();
            if (integrations.sms(phone, "edu 인증번호 " + pin + " (5분 이내 입력)")) {
                db.sql("""
                    INSERT INTO tb_recovery(account_id,purpose,secret_key,session_key,expires_at)
                    VALUES(?,?,?,?,?)
                    """).params(a.id, purpose, recoveryDigest(a.id, sessionKey, pin), sessionKey, now.plusMinutes(5)).update();
            }
        });
    }

    @Transactional
    Optional<String> recover(Input input, String purpose, String sessionId) {
        String pin = input.get("pin");
        Input.require(pin.matches("[0-9]{6}"), "6자리 인증번호를 입력해 주세요.");
        String password = input.fields().getOrDefault("password", "");
        if (purpose.equals("RESET")) {
            validatePassword(password);
        }
        String sessionKey = crypto.lookup("session", sessionId);
        var attempt = db.sql("""
            SELECT id,account_id,secret_key FROM tb_recovery
            WHERE session_key=? AND purpose=? AND used=false AND attempts<5 AND expires_at>?
            ORDER BY id DESC LIMIT 1 FOR UPDATE
            """).params(sessionKey, purpose, LocalDateTime.now(clock)).query().listOfRows().stream().findFirst();
        if (attempt.isEmpty()) {
            return Optional.empty();
        }
        var row = attempt.get();
        long id = ((Number) row.get("id")).longValue();
        long accountId = ((Number) row.get("account_id")).longValue();
        db.sql("UPDATE tb_recovery SET attempts=attempts+1 WHERE id=?").param(id).update();
        if (!MessageDigest.isEqual(row.get("secret_key").toString().getBytes(StandardCharsets.US_ASCII),
                recoveryDigest(accountId, sessionKey, pin).getBytes(StandardCharsets.US_ASCII))) {
            return Optional.empty();
        }
        Account account = get(accountId);
        db.sql("UPDATE tb_recovery SET used=true WHERE account_id=?").param(accountId).update();
        if (!account.enabled) {
            return Optional.empty();
        }
        if (purpose.equals("RESET")) {
            account.passwordHash = encoder.encode(password);
            account.authVersion++;
            return Optional.of("비밀번호를 변경했습니다.");
        }
        String ids = accounts.findTop20ByPhoneKeyAndEnabledTrueAndRoleIn(account.phoneKey,
            List.of(Account.Role.values())).stream().map(this::login)
            .collect(java.util.stream.Collectors.joining(", "));
        return Optional.of("등록된 ID는 " + ids + "입니다.");
    }

    public Account get(long id) {
        return find(id).orElseThrow(Input::missing);
    }

    public Optional<Account> find(long id) { return accounts.findById(id); }

    List<Account> all() {
        return accounts.findAllByOrderByIdDesc();
    }

    String login(Account account) { return crypto.decrypt("login", account.loginCipher); }
    String name(Account account) { return crypto.decrypt("name", account.nameCipher); }
    public String phone(Account account) { return crypto.decrypt("phone", account.phoneCipher); }

    private Optional<Account> byLogin(String value) {
        String login = normalizeLogin(value);
        return login.length() <= 80 ? accounts.findByLoginKey(crypto.lookup("login", login)) : Optional.empty();
    }

    private static String normalizeLogin(String value) {
        String login = value.strip().toLowerCase(Locale.ROOT);
        if (login.matches("(vendor-)?[0-9 -]+")) {
            return login.startsWith("vendor-") ? "vendor-" + Input.normalized(login.substring(7)).replace("-", "")
                : Input.normalized(login).replace("-", "");
        }
        return login;
    }

    private String recoveryDigest(long id, String session, String pin) {
        return crypto.lookup("recovery", id + ":" + session + ":" + pin);
    }

    private Account build(String login, String name, String phone, String password, Account.Role role, boolean enabled) {
        validatePassword(password);
        Account account = new Account();
        account.loginKey = crypto.lookup("login", login);
        account.loginCipher = crypto.encrypt("login", login);
        account.nameCipher = crypto.encrypt("name", name);
        account.phoneCipher = crypto.encrypt("phone", phone);
        account.phoneKey = crypto.lookup("phone", phone);
        account.passwordHash = encoder.encode(password);
        account.role = role;
        account.enabled = enabled;
        return account;
    }

    private static String validLogin(String value) {
        String login = value.strip().toLowerCase(Locale.ROOT);
        Input.require(login.matches("[a-z][a-z0-9._-]{3,39}") && !login.startsWith("vendor-"),
            "ID는 영문자로 시작하는 4~40자의 영문자, 숫자, 점, 밑줄, 하이픈을 사용해 주세요.");
        return login;
    }

    private static void validatePassword(String value) {
        Input.require(value.length() >= 12 && value.length() <= 128, "비밀번호는 12~128자로 입력해 주세요.");
    }
}
