package kr.edu.account;

import java.security.Principal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import kr.edu.common.Input;

@Service
public class MenuAccess {
    private static final String MENU_KEYS = Arrays.stream(Menu.values())
        .map(menu -> "SELECT '" + menu.name() + "' AS menu")
        .collect(Collectors.joining(" UNION ALL "));
    private static final String ACCESS_SQL = """
        SELECT menu_keys.menu, account.role, account.enabled AS account_enabled,
            COALESCE(setting.enabled, TRUE) AS globally_enabled, permission.allowed AS user_allowed,
            personal.account_id IS NOT NULL AS personal_scope, role_scope.restricted AS role_scope,
            CASE WHEN menu_keys.menu='MENUS' AND permission.allowed=FALSE THEN
                account.id=(SELECT MIN(id) FROM tb_account WHERE role='ADMIN' AND enabled=TRUE)
                AND NOT EXISTS (
                    SELECT 1 FROM tb_account admin
                    LEFT JOIN tb_account_menu admin_permission ON admin_permission.account_id=admin.id
                        AND admin_permission.menu='MENUS'
                    WHERE admin.role='ADMIN' AND admin.enabled=TRUE AND COALESCE(admin_permission.allowed, TRUE)
                )
            ELSE FALSE END AS recovery_admin,
            EXISTS (
                SELECT 1 FROM tb_permission_bundle bundle
                JOIN tb_permission_bundle_menu grant_menu ON grant_menu.bundle_id=bundle.id
                WHERE bundle.role=account.role AND grant_menu.menu=menu_keys.menu AND (
                    (personal.account_id IS NOT NULL AND EXISTS (
                        SELECT 1 FROM tb_account_permission_bundle assignment
                        WHERE assignment.bundle_id=bundle.id AND assignment.account_id=account.id
                    ))
                    OR (personal.account_id IS NULL AND role_scope.restricted=TRUE AND bundle.default_for_role=TRUE)
                )
            ) AS bundle_grant
        FROM tb_account account
        CROSS JOIN (%s) menu_keys
        LEFT JOIN tb_menu_setting setting ON setting.menu=menu_keys.menu
        LEFT JOIN tb_account_menu permission ON permission.account_id=account.id AND permission.menu=menu_keys.menu
        LEFT JOIN tb_account_bundle_scope personal ON personal.account_id=account.id
        LEFT JOIN tb_role_bundle_scope role_scope ON role_scope.role=account.role
        WHERE account.id=:account
        """.formatted(MENU_KEYS);

    private final JdbcClient db;
    private final AccountService accounts;

    MenuAccess(JdbcClient db, AccountService accounts) {
        this.db = db;
        this.accounts = accounts;
    }

    public enum Menu {
        LEARN("오늘의 학습", "/learn", "/learn/lessons", "/learn/quiz"),
        TEXTBOOKS("전과목 학습", "/learn/textbooks"),
        READING("필독서", "/learn/reading"), TUTOR("학습 코칭", "/tutor"),
        REPORTS("학습 리포트", "/reports"), STUDIO("콘텐츠 제작", "/studio"),
        ACCOUNTS("사용자 관리", "/admin/accounts", "/admin/groups", "/admin/invitations"),
        GUARDIANS("학부모 연결", "/admin/guardians"), CURRICULUM("판본·AI 생성 관리", "/admin/curriculum"),
        MENUS("메뉴 관리", "/admin/menus"), HISTORY("수정 이력 관리", "/admin/history"),
        USAGE("기능 이용 현황", "/admin/usage"), SETTINGS("계정 설정", "/settings");

        private final String label;
        private final String path;
        private final String[] relatedPaths;

        Menu(String label, String path, String... relatedPaths) {
            this.label = label;
            this.path = path;
            this.relatedPaths = relatedPaths;
        }

        public String label() { return label; }

        boolean eligible(Account.Role role) {
            return switch (this) {
                case LEARN, TEXTBOOKS, READING, TUTOR -> role != Account.Role.VENDOR;
                case STUDIO -> role.managesGroups();
                case ACCOUNTS, GUARDIANS, CURRICULUM, MENUS, HISTORY, USAGE -> role == Account.Role.ADMIN;
                case REPORTS, SETTINGS -> true;
            };
        }

        String[] patterns() {
            var paths = Arrays.stream(relatedPaths).flatMap(root -> Stream.of(root, root + "/**"));
            return Stream.concat(this == LEARN ? Stream.of(path, path + "/") : Stream.of(path, path + "/**"), paths)
                .toArray(String[]::new);
        }

        public boolean canDisableGlobally() { return this != MENUS; }
    }

    public enum Navigation {
        LEARN(Menu.LEARN, "learn"), TEXTBOOKS(Menu.TEXTBOOKS, "textbooks"), READING(Menu.READING, "reading"),
        TUTOR(Menu.TUTOR, "tutor"), REPORTS(Menu.REPORTS, "reports"), STUDIO(Menu.STUDIO, "studio"),
        ACCOUNTS(Menu.ACCOUNTS, "admin"), GUARDIANS(Menu.GUARDIANS, "guardians"),
        CURRICULUM(Menu.CURRICULUM, "curriculum"), MENUS(Menu.MENUS, "menus"),
        HISTORY(Menu.HISTORY, "activity-history"), USAGE(Menu.USAGE, "activity-usage"), SETTINGS(Menu.SETTINGS, "settings");

        private final Menu menu;
        private final String label;
        private final String path;
        private final String section;

        Navigation(Menu menu, String section) {
            this.menu = menu;
            this.label = menu.label;
            this.path = menu.path;
            this.section = section;
        }

        public String label() { return label; }
        public String path() { return path; }
        public String section() { return section; }
    }

    enum Direction { UP, DOWN }

    enum Source {
        ACCOUNT("계정 사용 중지"), ROLE_INELIGIBLE("역할에서 사용할 수 없음"), GLOBAL("전체 사용 중지"),
        DIRECT("사용자별 설정"), ADMIN_RECOVERY("관리자 권한 보호"), PERSONAL("사용자 지정 묶음"),
        ROLE_BUNDLE("역할 기본 묶음"), ROLE_DEFAULT("역할 기본 메뉴");

        private final String label;
        Source(String label) { this.label = label; }
        public String label() { return label; }
    }

    record Decision(Menu menu, Boolean userAllowed, boolean allowed, Source source) { }

    List<Navigation> navigation() {
        return navigation(db.sql("SELECT menu_order FROM tb_menu_navigation WHERE id=1").query(String.class).single());
    }

    private static List<Navigation> navigation(String stored) {
        var order = new LinkedHashSet<Navigation>();
        var byName = Arrays.stream(Navigation.values()).collect(Collectors.toMap(Navigation::name, item -> item));
        var saved = List.of(stored.split(","));
        for (String name : saved) {
            if (byName.containsKey(name)) {
                order.add(byName.get(name));
                if (Navigation.LEARN.name().equals(name)) {
                    if (!saved.contains(Navigation.TEXTBOOKS.name())) order.add(Navigation.TEXTBOOKS);
                    if (!saved.contains(Navigation.READING.name())) order.add(Navigation.READING);
                }
            }
        }
        order.addAll(Arrays.asList(Navigation.values()));
        return List.copyOf(order);
    }

    List<Navigation> navigation(Map<String, Boolean> access) {
        return navigation().stream().filter(item -> Boolean.TRUE.equals(access.get(item.menu.name()))).toList();
    }

    @Transactional
    public void move(Navigation item, Direction direction) {
        String stored = db.sql("SELECT menu_order FROM tb_menu_navigation WHERE id=1 FOR UPDATE").query(String.class).single();
        var order = new ArrayList<>(navigation(stored));
        int from = order.indexOf(item);
        int to = from + (direction == Direction.UP ? -1 : 1);
        if (to < 0 || to >= order.size()) return;
        Collections.swap(order, from, to);
        db.sql("UPDATE tb_menu_navigation SET menu_order=? WHERE id=1")
            .param(order.stream().map(Navigation::name).collect(Collectors.joining(","))).update();
    }

    boolean allows(long accountId, Menu menu) {
        return decisions(accountId, menu).stream().anyMatch(Decision::allowed);
    }

    public void require(Principal principal, Menu menu) {
        if (!allows(AccountView.id(principal), menu)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "이 메뉴를 사용할 권한이 없습니다.");
        }
    }

    Map<String, Boolean> visible(Account account) {
        return decisions(account.id(), null).stream().collect(Collectors.toMap(row -> row.menu().name(), Decision::allowed));
    }

    Map<Menu, Decision> decisions(long accountId) {
        var byMenu = new EnumMap<Menu, Decision>(Menu.class);
        decisions(accountId, null).forEach(decision -> byMenu.put(decision.menu(), decision));
        return byMenu;
    }

    private List<Decision> decisions(long accountId, Menu requested) {
        var statement = db.sql(ACCESS_SQL + (requested == null ? "" : " AND menu_keys.menu=:menu"))
            .param("account", accountId);
        if (requested != null) statement.param("menu", requested.name());
        return statement.query((rs, row) -> {
            var menu = Menu.valueOf(rs.getString("menu"));
            var role = Account.Role.valueOf(rs.getString("role"));
            Boolean userAllowed = rs.getObject("user_allowed", Boolean.class);
            if (!rs.getBoolean("account_enabled")) return new Decision(menu, userAllowed, false, Source.ACCOUNT);
            if (!menu.eligible(role)) return new Decision(menu, userAllowed, false, Source.ROLE_INELIGIBLE);
            if (menu.canDisableGlobally() && !rs.getBoolean("globally_enabled")) {
                return new Decision(menu, userAllowed, false, Source.GLOBAL);
            }
            if (rs.getBoolean("recovery_admin")) return new Decision(menu, userAllowed, true, Source.ADMIN_RECOVERY);
            if (userAllowed != null) return new Decision(menu, userAllowed, userAllowed, Source.DIRECT);
            if (menu == Menu.MENUS) return new Decision(menu, null, true, Source.ADMIN_RECOVERY);
            boolean granted = rs.getBoolean("bundle_grant");
            if (rs.getBoolean("personal_scope")) return new Decision(menu, null, granted, Source.PERSONAL);
            if (rs.getBoolean("role_scope")) return new Decision(menu, null, granted, Source.ROLE_BUNDLE);
            return new Decision(menu, null, true, Source.ROLE_DEFAULT);
        }).list();
    }

    boolean inGroup(long accountId) {
        return db.sql("SELECT management_group_id IS NOT NULL FROM tb_account WHERE id=?")
            .param(accountId).query(Boolean.class).single();
    }

    String home(Account account) {
        var visible = visible(account);
        String preferred = account.role().homePath();
        return Arrays.stream(Menu.values()).filter(menu -> menu.path.equals(preferred) && visible.get(menu.name()))
            .findFirst().or(() -> Arrays.stream(Menu.values())
                .filter(menu -> visible.get(menu.name())).findFirst())
            .map(menu -> menu.path).orElse("/");
    }

    Map<Menu, Boolean> globalSettings() {
        return db.sql("SELECT menu, enabled FROM tb_menu_setting")
            .query((rs, row) -> Map.entry(Menu.valueOf(rs.getString("menu")), rs.getBoolean("enabled")))
            .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    void setEnabled(Menu menu, boolean enabled) {
        db.sql("INSERT INTO tb_menu_setting(menu, enabled) VALUES(?,?) ON DUPLICATE KEY UPDATE enabled=VALUES(enabled)")
            .params(menu.name(), enabled).update();
    }

    @Transactional
    public void setAllowed(long actorId, long userId, Menu menu, Boolean allowed) {
        Account account = accounts.managedAccount(actorId, userId);
        if (!allows(actorId, Menu.MENUS)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        Input.require(menu.eligible(account.role()), "사용자의 역할에서 제공하는 메뉴를 선택해 주세요.");
        Input.require(menu != Menu.MENUS || actorId != userId || !Boolean.FALSE.equals(allowed),
            "자신의 메뉴 관리 권한은 해제할 수 없습니다.");
        if (allowed == null) {
            db.sql("DELETE FROM tb_account_menu WHERE account_id=? AND menu=?").params(userId, menu.name()).update();
            return;
        }
        db.sql("""
            INSERT INTO tb_account_menu(account_id, menu, allowed) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE allowed=VALUES(allowed)
            """).params(account.id(), menu.name(), allowed).update();
    }
}
