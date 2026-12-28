package kr.edu.account;

import static kr.edu.common.Records.number;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ManagementGroups {
    public static final String OWNERS = "(SELECT owner_id FROM v_management_access WHERE account_id=?)";

    private final JdbcClient db;
    private final Records records;

    ManagementGroups(JdbcClient db, Records records) {
        this.db = db;
        this.records = records;
    }

    public Set<Long> ownerIds(long accountId) {
        return db.sql("SELECT owner_id FROM v_management_access WHERE account_id=?")
            .param(accountId).query(Long.class).set();
    }

    List<Group> all() {
        return records.list("SELECT id,name FROM tb_management_group ORDER BY name,id").stream()
            .map(row -> new Group(number(row, "id"), row.get("name").toString())).toList();
    }

    Map<Long, Group> memberships() {
        Map<Long, Group> memberships = new HashMap<>();
        records.list("""
            SELECT a.id AS account_id,g.id,g.name FROM tb_account a
            JOIN tb_management_group g ON g.id=a.management_group_id
            """).forEach(row -> memberships.put(number(row, "account_id"),
                new Group(number(row, "id"), row.get("name").toString())));
        return memberships;
    }

    @Transactional
    long save(long actor, Long editedId, String name, List<Long> submitted) {
        String label = Input.bounded(name.strip(), 80);
        Input.require(!label.isBlank(), "그룹 이름을 입력해 주세요.");
        List<Long> selected = submitted.stream().distinct().toList();
        List<Long> ids = selected.isEmpty() ? List.of(0L) : selected;
        long groupId = editedId == null ? records.insert("INSERT INTO tb_management_group(name) VALUES(?)", label)
            : number(records.one("SELECT id FROM tb_management_group WHERE id=? FOR UPDATE", editedId), "id");
        var locked = db.sql("""
            SELECT id,role,enabled,management_group_id FROM tb_account
            WHERE id=:actor OR id IN (:members) OR management_group_id=:groupId ORDER BY id FOR UPDATE
            """).param("actor", actor).param("members", ids).param("groupId", groupId).query().listOfRows();
        requireAdmin(locked.stream().filter(row -> number(row, "id") == actor).findFirst().orElse(Map.of()));
        var members = locked.stream().filter(row -> selected.contains(number(row, "id"))).toList();
        Input.require(members.size() == selected.size(), "선택한 사용자 정보를 다시 확인해 주세요.");
        for (var row : members) {
            Input.require(Account.Role.valueOf(row.get("role").toString()).managesGroups(),
                "교사과 관리자 계정을 그룹에 추가할 수 있습니다.");
            Input.require(row.get("management_group_id") == null || number(row, "management_group_id") == groupId,
                "다른 그룹에 속한 사용자는 기존 그룹에서 먼저 제외해 주세요.");
        }
        records.write("UPDATE tb_management_group SET name=? WHERE id=?", label, groupId);
        db.sql("UPDATE tb_account SET management_group_id=NULL WHERE management_group_id=:groupId AND id NOT IN (:members)")
            .param("groupId", groupId).param("members", ids).update();
        db.sql("UPDATE tb_account SET management_group_id=:groupId WHERE id IN (:members)")
            .param("groupId", groupId).param("members", ids).update();
        return groupId;
    }

    @Transactional
    void delete(long actor, long id) {
        records.one("SELECT id FROM tb_management_group WHERE id=? FOR UPDATE", id);
        requireAdmin(records.one("SELECT role,enabled FROM tb_account WHERE id=? FOR UPDATE", actor));
        records.write("DELETE FROM tb_management_group WHERE id=?", id);
    }

    private static void requireAdmin(Map<String, Object> row) {
        if (!"ADMIN".equals(row.get("role")) || !Boolean.TRUE.equals(row.get("enabled"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    record Group(long id, String name) { }
}
