package kr.edu.learning;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class Learning {
    private final JdbcClient db;
    private final Records records;
    private final Clock clock;

    Learning(JdbcClient db, Records records, Clock clock) {
        this.db = db;
        this.records = records;
        this.clock = clock;
    }

    List<Lesson> lessons(long learner) {
        return db.sql("""
            SELECT l.*, CASE WHEN c.learner_id IS NULL THEN FALSE ELSE TRUE END AS completed
            FROM edu_lesson l LEFT JOIN edu_completion c ON c.lesson_id=l.id AND c.learner_id=?
            WHERE l.status='PUBLISHED' ORDER BY l.id DESC LIMIT 100
            """).param(learner).query(this::lessonRow).list();
    }

    Lesson lesson(long id, long learner) {
        return db.sql("""
            SELECT l.*, CASE WHEN c.learner_id IS NULL THEN FALSE ELSE TRUE END AS completed
            FROM edu_lesson l LEFT JOIN edu_completion c ON c.lesson_id=l.id AND c.learner_id=?
            WHERE l.id=? AND l.status='PUBLISHED'
            """).params(learner, id).query(this::lessonRow).optional().orElseThrow(Input::missing);
    }

    @Transactional
    public void complete(long learner, long id) {
        lockAccount(learner);
        lesson(id, learner);
        if (db.sql("SELECT lesson_id FROM edu_completion WHERE learner_id=? AND lesson_id=?")
                .params(learner, id).query(Long.class).optional().isEmpty()) {
            records.write("INSERT INTO edu_completion VALUES(?,?,?)", learner, id, LocalDateTime.now(clock));
        }
    }

    @Transactional
    public long start(long learner, Concept concept) {
        lockAccount(learner);
        var now = LocalDateTime.now(clock);
        db.sql("DELETE FROM edu_attempt WHERE learner_id=? AND submitted_at IS NULL AND issued_at<?")
            .params(learner, now.minusMinutes(30)).update();
        var latest = db.sql("""
            SELECT id FROM edu_attempt WHERE learner_id=? AND concept=? AND submitted_at IS NULL
            ORDER BY id DESC LIMIT 1
            """).params(learner, concept.name()).query(Long.class).optional();
        if (latest.isPresent()) return latest.get();
        var exercise = concept.generate();
        return records.insert("""
            INSERT INTO edu_attempt(learner_id,concept,left_value,right_value,issued_at) VALUES(?,?,?,?,?)
            """, learner, concept.name(), exercise.left(), exercise.right(), now);
    }

    Quiz quiz(long learner, long id) {
        var row = records.one("""
            SELECT * FROM edu_attempt WHERE learner_id=? AND id=?
            AND (submitted_at IS NOT NULL OR issued_at>=?)
            """, learner, id, LocalDateTime.now(clock).minusMinutes(30));
        var concept = Concept.valueOf(row.get("concept").toString());
        var exercise = concept.exercise((int) Records.number(row, "left_value"), (int) Records.number(row, "right_value"));
        Boolean correct = row.get("correct") == null ? null : Boolean.TRUE.equals(row.get("correct"));
        return new Quiz(id, concept, exercise.question(), exercise.hint(), correct,
            correct == null ? null : exercise.explanation());
    }

    @Transactional
    public boolean submit(long learner, long id, int answer) {
        var row = records.one("SELECT * FROM edu_attempt WHERE learner_id=? AND id=? FOR UPDATE", learner, id);
        if (row.get("submitted_at") != null) return false;
        var now = LocalDateTime.now(clock);
        var issued = Records.dateTime(row, "issued_at");
        Input.require(!issued.isBefore(now.minusMinutes(30)), "연습 시간이 지나 새 문제를 시작해 주세요.");
        var exercise = Concept.valueOf(row.get("concept").toString())
            .exercise((int) Records.number(row, "left_value"), (int) Records.number(row, "right_value"));
        long seconds = Math.max(0, java.time.Duration.between(issued, now).toSeconds());
        records.write("UPDATE edu_attempt SET submitted_at=?,correct=?,elapsed_seconds=? WHERE learner_id=? AND id=?",
            now, answer == exercise.answer(), seconds, learner, id);
        return true;
    }

    List<Progress> progress(long learner, int days) {
        var stats = db.sql("""
            SELECT concept,COUNT(*) AS attempts,SUM(CASE WHEN correct THEN 1 ELSE 0 END) AS solved,
                AVG(elapsed_seconds) AS seconds
            FROM edu_attempt WHERE learner_id=? AND submitted_at>=? GROUP BY concept
            """).params(learner, LocalDateTime.now(clock).minusDays(days))
            .query((rs,n) -> new Progress(Concept.valueOf(rs.getString("concept")), rs.getLong("attempts"),
                rs.getLong("solved"), Math.round(rs.getDouble("seconds")))).list();
        return Arrays.stream(Concept.values()).map(concept -> stats.stream().filter(p -> p.concept() == concept)
            .findFirst().orElse(new Progress(concept, 0, 0, 0))).toList();
    }

    Concept next(List<Progress> progress) {
        return progress.stream().min(Comparator.comparingDouble(Progress::priority)).orElseThrow().concept();
    }

    private void lockAccount(long id) {
        records.one("SELECT id FROM tb_account WHERE id=? AND enabled=TRUE FOR UPDATE", id);
    }

    private Lesson lessonRow(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Lesson(rs.getLong("id"), Concept.valueOf(rs.getString("concept")), rs.getString("title"),
            rs.getString("body"), rs.getString("source_reference"), rs.getBoolean("completed"));
    }

    record Lesson(long id, Concept concept, String title, String body, String source, boolean completed) { }
    record Quiz(long id, Concept concept, String question, String hint, Boolean correct, String explanation) { }
    record Progress(Concept concept, long attempts, long solved, long seconds) {
        public long percent() { return attempts == 0 ? 0 : Math.round(100.0 * solved / attempts); }
        double priority() { return attempts == 0 ? 0.55 : (double) solved / attempts - Math.min(seconds, 180) / 1800.0; }
    }
}