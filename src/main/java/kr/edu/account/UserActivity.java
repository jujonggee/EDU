package kr.edu.account;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import kr.edu.account.ActivityRoutes.Section;
import kr.edu.account.ActivityRoutes.Type;
import kr.edu.common.Crypto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class UserActivity {
    private static final int PAGE_SIZE = 50;
    private static final String PERIOD = " occurred_at >= :start AND occurred_at < :end ";
    private final JdbcClient db;
    private final Clock clock;
    private final Crypto crypto;

    UserActivity(JdbcClient db, Clock clock, Crypto crypto) {
        this.db = db;
        this.clock = clock;
        this.crypto = crypto;
    }

    void record(long actor, Section section, Type type, String label, String target) {
        if (type == Type.CHANGE || type == Type.DELEGATED) {
            db.sql("""
                INSERT INTO tb_user_activity
                    (occurred_at, actor_id, actor_name_cipher, actor_role, menu, activity_type, action_label, target_label)
                SELECT :occurredAt, :actor, a.name_cipher, a.role, :menu, :type, :label, :target
                FROM (SELECT 1) AS recorded LEFT JOIN tb_account a ON a.id=:actor
                """).param("occurredAt", LocalDateTime.now(clock)).param("actor", actor)
                .param("menu", section.name()).param("type", type.name()).param("label", label)
                .param("target", target).update();
        } else {
            db.sql("""
                INSERT INTO tb_user_activity (occurred_at, actor_id, menu, activity_type, action_label)
                VALUES (?, ?, ?, ?, ?)
                """).params(LocalDateTime.now(clock), actor, section.name(), type.name(), label).update();
        }
    }

    void delegated(long admin, long user, Section section, String label, String target) {
        String subject = "대리 접속 계정 #" + user + (target == null ? "" : " · " + target);
        record(admin, section, Type.DELEGATED, label.substring(0, Math.min(100, label.length())),
            subject.substring(0, Math.min(180, subject.length())));
    }

    History history(Period period, Long actor, Section section, long requestedPage) {
        String filter = " WHERE activity_type IN ('CHANGE','DELEGATED') AND " + PERIOD
            + (actor == null ? "" : " AND actor_id = :actor")
            + (section == null ? "" : " AND menu = :menu");
        long count = historyQuery("SELECT COUNT(*) FROM tb_user_activity" + filter, period, actor, section)
            .query(Long.class).single();
        long pages = count == 0 ? 1 : (count - 1) / PAGE_SIZE + 1;
        long page = Math.max(1, Math.min(pages, requestedPage));
        var entries = historyQuery("""
            SELECT occurred_at, actor_id, actor_name_cipher, actor_role, menu, action_label, target_label
            FROM tb_user_activity
            """ + filter + " ORDER BY occurred_at DESC, id DESC LIMIT :limit OFFSET :offset", period, actor, section)
            .param("limit", PAGE_SIZE).param("offset", (page - 1) * PAGE_SIZE)
            .query((rs, n) -> new HistoryEntry(rs.getObject("occurred_at", LocalDateTime.class), rs.getLong("actor_id"),
                crypto.decrypt("name", rs.getString("actor_name_cipher")), roleLabel(rs.getString("actor_role")),
                Section.valueOf(rs.getString("menu")).label(), rs.getString("action_label"), rs.getString("target_label")))
            .list();
        return new History(entries, count, page, pages);
    }

    private JdbcClient.StatementSpec historyQuery(String sql, Period period, Long actor, Section section) {
        var query = periodQuery(sql, period);
        if (actor != null) query.param("actor", actor);
        if (section != null) query.param("menu", section.name());
        return query;
    }

    List<ActorOption> actors() {
        return db.sql("""
            SELECT e.actor_id, COALESCE(a.name_cipher, e.actor_name_cipher) AS name_cipher, a.id IS NULL AS deleted
            FROM (
                SELECT MAX(id) AS latest FROM tb_user_activity WHERE activity_type IN ('CHANGE','DELEGATED') GROUP BY actor_id
            ) edits
            JOIN tb_user_activity e ON e.id=edits.latest
            LEFT JOIN tb_account a ON a.id=e.actor_id
            ORDER BY e.actor_id
            """).query((rs, n) -> new ActorOption(rs.getLong("actor_id"),
                crypto.decrypt("name", rs.getString("name_cipher")), rs.getBoolean("deleted"))).list();
    }

    Usage usage(Period period, Section section) {
        var summary = periodQuery("""
            SELECT COUNT(DISTINCT actor_id) AS actors,
                COUNT(CASE WHEN activity_type='VIEW' THEN 1 END) AS views,
                COUNT(CASE WHEN activity_type<>'VIEW' THEN 1 END) AS actions
            FROM tb_user_activity WHERE activity_type<>'DELEGATED' AND
            """ + PERIOD, period).query((rs, n) -> new UsageSummary(rs.getLong("actors"), rs.getLong("views"),
                rs.getLong("actions"))).single();
        var menus = periodQuery("""
            SELECT menu, COUNT(*) AS uses, COUNT(DISTINCT actor_id) AS actors
            FROM tb_user_activity WHERE activity_type='VIEW' AND
            """ + PERIOD + " GROUP BY menu ORDER BY uses DESC, menu", period)
            .query((rs, n) -> new UsageRow(Section.valueOf(rs.getString("menu")).label(), "", rs.getLong("uses"),
                rs.getLong("actors"))).list();
        var features = periodQuery("""
            SELECT menu, action_label, COUNT(*) AS uses, COUNT(DISTINCT actor_id) AS actors
            FROM tb_user_activity WHERE activity_type IN ('FEATURE','CHANGE') AND
            """ + PERIOD + (section == null ? "" : " AND menu=:menu")
            + " GROUP BY menu, action_label ORDER BY uses DESC, menu, action_label", period);
        if (section != null) features.param("menu", section.name());
        var featureRows = features.query((rs, n) -> new UsageRow(rs.getString("action_label"),
            Section.valueOf(rs.getString("menu")).label(), rs.getLong("uses"), rs.getLong("actors"))).list();
        return new Usage(summary, menus, featureRows);
    }

    private JdbcClient.StatementSpec periodQuery(String sql, Period period) {
        return db.sql(sql).param("start", period.from().atStartOfDay()).param("end", period.to().plusDays(1).atStartOfDay());
    }

    private static String roleLabel(String role) {
        return role == null ? "" : Account.Role.valueOf(role).label();
    }

    record Period(LocalDate from, LocalDate to) { }
    record ActorOption(long id, String name, boolean deleted) {
        public String label() { return name + " #" + id + (deleted ? " (삭제된 계정)" : ""); }
    }
    record HistoryEntry(LocalDateTime time, long actor, String name, String role, String menu, String action, String target) { }
    record History(List<HistoryEntry> entries, long count, long page, long pages) { }
    record UsageSummary(long actors, long views, long actions) { }
    record UsageRow(String label, String menu, long uses, long actors) { }
    record Usage(UsageSummary summary, List<UsageRow> menus, List<UsageRow> features) { }
}
