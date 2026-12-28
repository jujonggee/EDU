package kr.edu.learning;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class GuidedStudy {
    private final JdbcClient db;
    private final Records records;
    private final Clock clock;

    GuidedStudy(JdbcClient db, Records records, Clock clock) {
        this.db = db;
        this.records = records;
        this.clock = clock;
    }

    record UnitProgress(int attempts, int bestPercent) {}
    record Summary(StudyCatalog.Subject subject, int units, int attempts, int correct, int questions) {
        public long percent() { return questions == 0 ? 0 : Math.round(100.0 * correct / questions); }
    }
    record Feedback(int selected, int expected, String explanation) {
        public boolean correct() { return selected == expected; }
    }
    record Result(int correct, int total, List<Feedback> feedback) {}
    record Attempt(String id, int correct, int total, String date) {}

    List<Attempt> recent(long learner, StudyCatalog.Unit unit) {
        return db.sql("""
            SELECT submission_id,correct_count,question_count,submitted_at FROM edu_study_attempt
            WHERE learner_id=? AND unit_id=? ORDER BY submitted_at DESC, submission_id DESC LIMIT 5
            """).params(learner, unit.id()).query((rs, n) ->
                new Attempt(rs.getString("submission_id"), rs.getInt("correct_count"),
                    rs.getInt("question_count"), rs.getTimestamp("submitted_at").toLocalDateTime()
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")))).list();
    }

    String latestUnit(long learner) {
        return db.sql("""
            SELECT unit_id FROM edu_study_attempt WHERE learner_id=?
            ORDER BY submitted_at DESC, submission_id DESC LIMIT 1
            """).param(learner).query(String.class).optional().orElse(null);
    }

    Map<String, UnitProgress> progress(long learner) {
        return db.sql("""
            SELECT unit_id, COUNT(*) AS attempts, MAX(100.0 * correct_count / question_count) AS best
            FROM edu_study_attempt WHERE learner_id=? GROUP BY unit_id
            """).param(learner).query((rs, n) -> Map.entry(rs.getString("unit_id"),
                new UnitProgress(rs.getInt("attempts"), (int) Math.round(rs.getDouble("best")))))
            .list().stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    List<Summary> summary(long learner, int days) {
        return db.sql("""
            SELECT subject, COUNT(DISTINCT unit_id) AS units, COUNT(*) AS attempts,
                SUM(correct_count) AS correct_count, SUM(question_count) AS questions
            FROM edu_study_attempt WHERE learner_id=? AND submitted_at>=? GROUP BY subject ORDER BY subject
            """).params(learner, LocalDateTime.now(clock).minusDays(days)).query((rs, n) ->
                new Summary(StudyCatalog.Subject.valueOf(rs.getString("subject")), rs.getInt("units"),
                    rs.getInt("attempts"), rs.getInt("correct_count"), rs.getInt("questions"))).list();
    }

    @Transactional
    public boolean submit(long learner, StudyCatalog.Unit unit, UUID submission, Map<String, String> fields) {
        var questions = unit.questions();
        var answers = IntStream.range(0, questions.size()).mapToObj(index ->
            Long.toString(Input.number(fields.getOrDefault("q" + index, ""), 0, 3))).toList();
        records.one("SELECT id FROM tb_account WHERE id=? AND enabled=TRUE FOR UPDATE", learner);
        var existing = db.sql("SELECT unit_id FROM edu_study_attempt WHERE learner_id=? AND submission_id=?")
            .params(learner, submission.toString()).query(String.class).optional();
        if (existing.isPresent()) {
            Input.require(existing.get().equals(unit.id()), "학습 화면에서 다시 제출해 주세요.");
            return false;
        }
        int correct = (int) IntStream.range(0, questions.size())
            .filter(index -> Integer.parseInt(answers.get(index)) == questions.get(index).correct()).count();
        records.write("""
            INSERT INTO edu_study_attempt(learner_id,submission_id,unit_id,subject,answers,correct_count,question_count,submitted_at)
            VALUES(?,?,?,?,?,?,?,?)
            """, learner, submission.toString(), unit.id(), unit.subject().name(), String.join(",", answers),
            correct, questions.size(), LocalDateTime.now(clock));
        return true;
    }

    Result result(long learner, StudyCatalog.Unit unit, UUID submission) {
        return db.sql("""
            SELECT answers,correct_count,question_count FROM edu_study_attempt
            WHERE learner_id=? AND unit_id=? AND submission_id=?
            """).params(learner, unit.id(), submission.toString()).query((rs, n) -> {
                var answers = rs.getString("answers").split(",");
                var questions = unit.questions();
                var feedback = answers.length == questions.size() ? IntStream.range(0, answers.length)
                    .mapToObj(i -> new Feedback(Integer.parseInt(answers[i]), questions.get(i).correct(),
                        questions.get(i).explanation())).toList() : List.<Feedback>of();
                return new Result(rs.getInt("correct_count"), rs.getInt("question_count"), feedback);
            }).optional().orElseThrow(Input::missing);
    }
}
