package kr.edu.account;

import java.security.Principal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MenuAccess {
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

    boolean allows(long accountId, Account.Role role, Menu menu) {
        return menu.eligible(role) && db.sql("""
            SELECT COALESCE(s.enabled, TRUE)
                AND (COALESCE(p.allowed, TRUE)
                    OR (a.role='OWNER' AND EXISTS (SELECT 1 %s AND grant_menu.menu=:menu)))
            FROM tb_account a
            LEFT JOIN tb_menu_setting s ON s.menu=:menu
            LEFT JOIN tb_account_menu p ON p.account_id=a.id AND p.menu=:menu
            WHERE a.id=:id
            """.formatted(PermissionBundles.MENU_GRANTS)).param("menu", menu.name()).param("id", accountId)
            .param("account", accountId)
            .query(Boolean.class).optional().orElse(false);
    }

    public void require(Principal principal, Menu menu) {
        var account = accounts.get(AccountView.id(principal));
        if (!allows(account.id(), account.role(), menu)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "이 메뉴를 사용할 권한이 없습니다.");
        }
    }

    Map<String, Boolean> visible(Account account) {
        var global = globalSettings();
        var permissions = permissions(account.id());
        var bundleGrants = bundleGrants(account);
        var visible = Arrays.stream(Menu.values()).collect(Collectors.toMap(Menu::name,
            menu -> menu.eligible(account.role()) && global.getOrDefault(menu, true)
                && (permissions.getOrDefault(menu, true) || bundleGrants.contains(menu))));
        return visible;
    }

    Set<Menu> bundleGrants(Account account) {
        if (account.role() != Account.Role.OWNER) return Set.of();
        return db.sql("SELECT DISTINCT grant_menu.menu " + PermissionBundles.MENU_GRANTS)
            .param("account", account.id()).query((rs, row) -> Menu.valueOf(rs.getString("menu"))).set();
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

    Map<Menu, Boolean> permissions(long accountId) {
        return db.sql("SELECT menu, allowed FROM tb_account_menu WHERE account_id=?").param(accountId)
            .query((rs, row) -> Map.entry(Menu.valueOf(rs.getString("menu")), rs.getBoolean("allowed")))
            .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    void setEnabled(Menu menu, boolean enabled) {
        db.sql("INSERT INTO tb_menu_setting(menu, enabled) VALUES(?,?) ON DUPLICATE KEY UPDATE enabled=VALUES(enabled)")
            .params(menu.name(), enabled).update();
    }

    void setAllowed(Account account, Menu menu, boolean allowed) {
        if (!menu.eligible(account.role())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사용자의 역할에서 제공하는 메뉴를 선택해 주세요.");
        }
        db.sql("""
            INSERT INTO tb_account_menu(account_id, menu, allowed) VALUES(?,?,?)
            ON DUPLICATE KEY UPDATE allowed=VALUES(allowed)
            """).params(account.id(), menu.name(), allowed).update();
    }
}
