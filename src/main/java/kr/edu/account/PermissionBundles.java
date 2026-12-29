package kr.edu.account;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import kr.edu.account.Account.Role;
import kr.edu.account.MenuAccess.Menu;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PermissionBundles {
    record Bundle(long id, String name, boolean defaultForRole) { }
    record Editor(Long id, Role role, String name, boolean defaultForRole, Set<Menu> menus) { }
    private record Definition(Role role, String name, boolean defaultForRole) { }

    private final JdbcClient db;
    private final Records records;

    PermissionBundles(JdbcClient db, Records records) {
        this.db = db;
        this.records = records;
    }

    List<Bundle> forRole(Role role) {
        return db.sql("SELECT id,name,default_for_role FROM tb_permission_bundle WHERE role=? ORDER BY name,id")
            .param(role.name()).query((rs, row) -> new Bundle(rs.getLong("id"), rs.getString("name"),
                rs.getBoolean("default_for_role"))).list();
    }

    List<Menu> availableMenus(Role role) {
        return Arrays.stream(Menu.values()).filter(menu -> menu.eligible(role)).toList();
    }

    Editor editor(Long id, Role role) {
        if (id == null) return new Editor(null, role, "", false, Set.of());
        var bundle = db.sql("SELECT role,name,default_for_role FROM tb_permission_bundle WHERE id=?").param(id)
            .query((rs, row) -> new Definition(Role.valueOf(rs.getString("role")), rs.getString("name"),
                rs.getBoolean("default_for_role"))).optional().orElseThrow(Input::missing);
        Set<Menu> menus = db.sql("SELECT menu FROM tb_permission_bundle_menu WHERE bundle_id=?")
            .param(id).query((rs, row) -> Menu.valueOf(rs.getString("menu"))).set();
        return new Editor(id, bundle.role(), bundle.name(), bundle.defaultForRole(), menus);
    }

    Set<Long> assigned(long user) {
        return db.sql("SELECT bundle_id FROM tb_account_permission_bundle WHERE account_id=?").param(user).query(Long.class).set();
    }

    boolean hasPersonalScope(long user) {
        return db.sql("SELECT account_id FROM tb_account_bundle_scope WHERE account_id=?")
            .param(user).query(Long.class).optional().isPresent();
    }

    boolean roleRestricted(Role role) {
        return db.sql("SELECT restricted FROM tb_role_bundle_scope WHERE role=?")
            .param(role.name()).query(Boolean.class).single();
    }

    private void lockRole(Role role) {
        db.sql("SELECT role FROM tb_role_bundle_scope WHERE role=? FOR UPDATE").param(role.name()).query(String.class).single();
    }

    @Transactional
    public long save(Long id, Role role, String name, boolean defaultForRole, Set<Menu> menus) {
        String label = Input.bounded(name.strip(), 80);
        Input.require(!label.isBlank(), "권한 묶음 이름을 입력해 주세요.");
        Input.require(availableMenus(role).containsAll(menus), "선택한 역할에서 제공하는 메뉴를 선택해 주세요.");
        lockRole(role);
        long bundle;
        try {
            if (id == null) {
                bundle = records.insert("INSERT INTO tb_permission_bundle(name,role,default_for_role) VALUES(?,?,?)",
                    label, role.name(), defaultForRole);
            } else {
                String storedRole = db.sql("SELECT role FROM tb_permission_bundle WHERE id=? FOR UPDATE").param(id).query(String.class)
                    .optional().orElseThrow(Input::missing);
                Input.require(storedRole.equals(role.name()), "저장된 권한 묶음의 역할을 확인해 주세요.");
                bundle = id;
                db.sql("UPDATE tb_permission_bundle SET name=?,default_for_role=? WHERE id=?")
                    .params(label, defaultForRole, bundle).update();
                db.sql("DELETE FROM tb_permission_bundle_menu WHERE bundle_id=?").param(bundle).update();
            }
        } catch (DuplicateKeyException e) {
            throw Input.bad("이미 사용 중인 권한 묶음 이름입니다.");
        }
        for (Menu menu : menus) {
            db.sql("INSERT INTO tb_permission_bundle_menu(bundle_id,menu) VALUES(?,?)").params(bundle, menu.name()).update();
        }
        if (defaultForRole) {
            db.sql("UPDATE tb_role_bundle_scope SET restricted=TRUE WHERE role=?").param(role.name()).update();
        }
        return bundle;
    }

    @Transactional
    public void restoreRoleDefaults(Role role) {
        lockRole(role);
        db.sql("UPDATE tb_permission_bundle SET default_for_role=FALSE WHERE role=? AND default_for_role=TRUE")
            .param(role.name()).update();
        db.sql("UPDATE tb_role_bundle_scope SET restricted=FALSE WHERE role=?").param(role.name()).update();
    }

    @Transactional
    public void assign(long user, Set<Long> bundles, boolean useBundles) {
        String role = db.sql("SELECT role FROM tb_account WHERE id=? FOR UPDATE").param(user).query(String.class)
            .optional().orElseThrow(Input::missing);
        if (!useBundles) {
            db.sql("DELETE FROM tb_account_permission_bundle WHERE account_id=?").param(user).update();
            db.sql("DELETE FROM tb_account_bundle_scope WHERE account_id=?").param(user).update();
            return;
        }
        if (!bundles.isEmpty()) {
            long valid = db.sql("SELECT COUNT(*) FROM tb_permission_bundle WHERE role=:role AND id IN (:bundles)")
                .param("role", role).param("bundles", bundles).query(Long.class).single();
            Input.require(valid == bundles.size(), "사용자의 역할에 맞는 권한 묶음을 선택해 주세요.");
        }
        db.sql("DELETE FROM tb_account_permission_bundle WHERE account_id=?").param(user).update();
        for (long bundle : bundles) {
            db.sql("INSERT INTO tb_account_permission_bundle(account_id,bundle_id) VALUES(?,?)").params(user, bundle).update();
        }
        db.sql("INSERT INTO tb_account_bundle_scope(account_id) VALUES(?) ON DUPLICATE KEY UPDATE account_id=VALUES(account_id)")
            .param(user).update();
    }
}
