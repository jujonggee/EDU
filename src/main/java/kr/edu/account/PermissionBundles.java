package kr.edu.account;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import kr.edu.account.MenuAccess.Menu;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class PermissionBundles {
    static final String MENU_GRANTS = """
        FROM tb_account_permission_bundle assignment JOIN tb_permission_bundle_menu grant_menu
            ON grant_menu.bundle_id=assignment.bundle_id
        WHERE assignment.account_id=:account
        """;

    record Bundle(long id, String name) { }
    record Editor(Long id, String name, Set<Menu> menus) { }

    private final JdbcClient db;
    private final Records records;

    PermissionBundles(JdbcClient db, Records records) {
        this.db = db;
        this.records = records;
    }

    List<Bundle> all() {
        return db.sql("SELECT id, name FROM tb_permission_bundle ORDER BY name,id")
            .query((rs, row) -> new Bundle(rs.getLong("id"), rs.getString("name"))).list();
    }

    List<Menu> availableMenus() {
        return Arrays.stream(Menu.values()).filter(menu -> menu.eligible(Account.Role.OWNER)).toList();
    }

    Editor editor(Long id) {
        if (id == null) return new Editor(null, "", Set.of());
        String name = db.sql("SELECT name FROM tb_permission_bundle WHERE id=?").param(id).query(String.class)
            .optional().orElseThrow(Input::missing);
        Set<Menu> menus = db.sql("SELECT menu FROM tb_permission_bundle_menu WHERE bundle_id=?")
            .param(id).query((rs, row) -> Menu.valueOf(rs.getString("menu"))).set();
        return new Editor(id, name, menus);
    }

    Set<Long> assigned(long user) {
        return db.sql("SELECT bundle_id FROM tb_account_permission_bundle WHERE account_id=?").param(user).query(Long.class).set();
    }

    @Transactional
    public long save(Long id, String name, Set<Menu> menus) {
        String label = Input.bounded(name.strip(), 80);
        Input.require(!label.isBlank(), "권한 묶음 이름을 입력해 주세요.");
        Input.require(!menus.isEmpty(), "메뉴 또는 지도 조회 대상 교사을 하나 이상 선택해 주세요.");
        Input.require(availableMenus().containsAll(menus), "교사에게 부여할 수 있는 메뉴를 선택해 주세요.");
        long bundle;
        try {
            if (id == null) {
                bundle = records.insert("INSERT INTO tb_permission_bundle(name) VALUES(?)", label);
            } else {
                bundle = db.sql("SELECT id FROM tb_permission_bundle WHERE id=? FOR UPDATE").param(id).query(Long.class)
                    .optional().orElseThrow(Input::missing);
                db.sql("UPDATE tb_permission_bundle SET name=? WHERE id=?").params(label, bundle).update();
                db.sql("DELETE FROM tb_permission_bundle_menu WHERE bundle_id=?").param(bundle).update();
            }
        } catch (DuplicateKeyException e) {
            throw Input.bad("이미 사용 중인 권한 묶음 이름입니다.");
        }
        for (Menu menu : menus) {
            db.sql("INSERT INTO tb_permission_bundle_menu(bundle_id,menu) VALUES(?,?)").params(bundle, menu.name()).update();
        }
        return bundle;
    }

    @Transactional
    public void assign(long user, Set<Long> bundles) {
        String role = db.sql("SELECT role FROM tb_account WHERE id=? FOR UPDATE").param(user).query(String.class)
            .optional().orElseThrow(Input::missing);
        Input.require(Account.Role.OWNER.name().equals(role), "권한 묶음은 교사 계정에만 부여할 수 있습니다.");
        if (!bundles.isEmpty()) {
            long valid = db.sql("SELECT COUNT(*) FROM tb_permission_bundle WHERE id IN (:bundles)")
                .param("bundles", bundles).query(Long.class).single();
            Input.require(valid == bundles.size(), "등록된 권한 묶음을 선택해 주세요.");
        }
        db.sql("DELETE FROM tb_account_permission_bundle WHERE account_id=?").param(user).update();
        for (long bundle : bundles) {
            db.sql("INSERT INTO tb_account_permission_bundle(account_id,bundle_id) VALUES(?,?)").params(user, bundle).update();
        }
    }
}
