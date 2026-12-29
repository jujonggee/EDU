package kr.edu.learning;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kr.edu.common.Input;
import kr.edu.common.Records;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class TextbookLibrary {
    private static final int MAX_ATTEMPTS = 4;
    private final JdbcClient db;
    private final Records records;
    private final ObjectMapper json;
    private final Clock clock;

    TextbookLibrary(JdbcClient db, Records records, ObjectMapper json, Clock clock) {
        this.db = db;
        this.records = records;
        this.json = json;
        this.clock = clock;
    }

    record Topic(String topic, String scope) {}
    record EditionInput(String seriesKey, int revision, int grade, int semester, StudyCatalog.Subject subject,
                        String course, String publisher, String bookTitle, String editionLabel, String sourceUrl,
                        LocalDate releasedOn, List<Topic> topics) {}
    record Edition(long id, String seriesKey, int revision, int grade, int semester, String subject,
                   String course, String publisher, String bookTitle, String editionLabel, String sourceUrl,
                   LocalDate releasedOn, LocalDateTime publishedAt) {
        public StudyCatalog.Subject category() { return StudyCatalog.Subject.valueOf(subject); }
        public boolean published() { return publishedAt != null; }
    }
    record UnitEntry(long id, String topic, String state) {}
    record Course(Edition edition, List<UnitEntry> units) {}
    record Job(long id, long editionId, String token, int attempts, String topic, String scope, Edition edition) {}
    record LessonContent(String title, String skill, int minutes, String goal, List<String> paragraphs,
                         String extension, List<StudyCatalog.Question> questions) {}
    record QueueCounts(String state, int count) {}
    record Retry(boolean updated, LocalDateTime nextAttempt) {}

    @Transactional
    public int register(List<EditionInput> entries, boolean common) {
        Input.require(entries != null && !entries.isEmpty() && entries.size() <= 1000, "교재 목록은 1~1,000개까지 등록할 수 있습니다.");
        records.one("SELECT id FROM tb_textbook_import_lock WHERE id=1 FOR UPDATE");
        int inserted = 0;
        for (var entry : entries) {
            validate(entry, common);
            var existing = db.sql("SELECT id FROM tb_textbook_edition WHERE series_key=? AND revision=?")
                .params(entry.seriesKey(), entry.revision()).query(Long.class).optional();
            if (existing.isPresent()) continue;
            var series = db.sql("""
                SELECT grade, semester, subject, publisher, course FROM tb_textbook_edition
                WHERE series_key=? ORDER BY revision DESC LIMIT 1
                """).param(entry.seriesKey()).query((rs, n) -> rs.getInt(1) == entry.grade()
                    && rs.getInt(2) == entry.semester() && rs.getString(3).equals(entry.subject().name())
                    && rs.getString(4).equals(entry.publisher()) && rs.getString(5).equals(entry.course())).optional();
            Input.require(series.orElse(true), "같은 교재 계열에서는 학년·학기·교과·출판사를 변경할 수 없습니다.");
            long edition = records.insert("""
                INSERT INTO tb_textbook_edition(series_key,revision,grade,semester,subject,course,publisher,
                  book_title,edition_label,source_url,released_on) VALUES(?,?,?,?,?,?,?,?,?,?,?)
                """, entry.seriesKey(), entry.revision(), entry.grade(), entry.semester(), entry.subject().name(),
                entry.course(), entry.publisher(), entry.bookTitle(), entry.editionLabel(), entry.sourceUrl(), entry.releasedOn());
            var now = LocalDateTime.now(clock);
            int position = 0;
            for (var topic : entry.topics()) {
                records.write("""
                    INSERT INTO tb_textbook_unit(edition_id,position_no,topic,scope_text,next_attempt) VALUES(?,?,?,?,?)
                    """, edition, ++position, topic.topic(), topic.scope(), now);
            }
            inserted++;
        }
        return inserted;
    }

    List<Edition> editions(int grade, int semester) {
        return db.sql("""
            SELECT * FROM tb_textbook_edition WHERE grade=? AND semester=?
            ORDER BY course,publisher,series_key,revision DESC
            """).params(grade, semester).query(Edition.class).list();
    }

    Course course(Edition edition) {
        return new Course(edition, db.sql("""
            SELECT id,topic,state FROM tb_textbook_unit WHERE edition_id=? ORDER BY position_no
            """).param(edition.id()).query(UnitEntry.class).list());
    }

    Edition edition(long id) {
        return db.sql("SELECT * FROM tb_textbook_edition WHERE id=?").param(id)
            .query(Edition.class).optional().orElseThrow(Input::missing);
    }

    Edition editionFor(String unitId) {
        if (!unitId.matches("book-[1-9][0-9]{0,17}")) return null;
        return db.sql("""
            SELECT e.* FROM tb_textbook_edition e JOIN tb_textbook_unit u ON e.id=u.edition_id
            WHERE u.id=? AND u.state='READY' AND (e.published_at IS NOT NULL OR e.revision=1)
            """).param(Long.parseLong(unitId.substring(5))).query(Edition.class).optional().orElseThrow(Input::missing);
    }

    StudyCatalog.Unit generatedUnit(String id) {
        var edition = editionFor(id);
        if (edition == null) throw Input.missing();
        var raw = db.sql("SELECT content_json FROM tb_textbook_unit WHERE id=? AND state='READY'")
            .param(Long.parseLong(id.substring(5))).query(String.class).optional().orElseThrow(Input::missing);
        try {
            var lesson = json.readValue(raw, LessonContent.class);
            return new StudyCatalog.Unit(id, edition.grade(), edition.category(), lesson.title(), lesson.skill(),
                lesson.minutes(), lesson.goal(), lesson.paragraphs(), lesson.extension(), lesson.questions());
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Stored textbook content is invalid", error);
        }
    }

    Job claim(Duration lease) {
        var now = LocalDateTime.now(clock);
        db.sql("""
            UPDATE tb_textbook_unit SET state='FAILED',claim_token=NULL,lease_until=NULL
            WHERE state='RUNNING' AND lease_until<=? AND attempts>=?
            """).params(now, MAX_ATTEMPTS).update();
        var ids = db.sql("""
            SELECT u.id FROM tb_textbook_unit u JOIN tb_textbook_edition e ON e.id=u.edition_id
            WHERE e.released_on<=? AND u.attempts<?
                AND ((u.state='QUEUED' AND u.next_attempt<=?) OR (u.state='RUNNING' AND u.lease_until<=?))
            ORDER BY CASE WHEN e.series_key LIKE 'common-%' THEN 1 ELSE 0 END,
                e.revision DESC,u.next_attempt,u.id LIMIT 12
            """).params(now.toLocalDate(), MAX_ATTEMPTS, now, now).query(Long.class).list();
        for (long id : ids) {
            String token = UUID.randomUUID().toString();
            int changed = db.sql("""
                UPDATE tb_textbook_unit SET state='RUNNING',attempts=attempts+1,claim_token=?,lease_until=?
                WHERE id=? AND attempts<? AND ((state='QUEUED' AND next_attempt<=?) OR (state='RUNNING' AND lease_until<=?))
                """).params(token, now.plus(lease), id, MAX_ATTEMPTS, now, now).update();
            if (changed == 0) continue;
            return db.sql("SELECT edition_id,attempts,topic,scope_text FROM tb_textbook_unit WHERE id=? AND claim_token=?")
                .params(id, token).query((rs, n) -> new Job(id, rs.getLong(1), token, rs.getInt(2),
                    rs.getString(3), rs.getString(4), null)).optional()
                .map(job -> new Job(job.id(), job.editionId(), job.token(), job.attempts(), job.topic(), job.scope(),
                    edition(job.editionId()))).orElse(null);
        }
        return null;
    }

    @Transactional
    public void complete(Job job, LessonContent lesson) throws JsonProcessingException {
        validateContent(lesson, job.edition().category());
        String payload = json.writeValueAsString(lesson);
        records.one("SELECT id FROM tb_textbook_edition WHERE id=? FOR UPDATE", job.editionId());
        int changed = db.sql("""
            UPDATE tb_textbook_unit SET state='READY',content_json=?,claim_token=NULL,lease_until=NULL
            WHERE id=? AND state='RUNNING' AND claim_token=?
            """).params(payload, job.id(), job.token()).update();
        if (changed == 0) return;
        db.sql("""
            UPDATE tb_textbook_edition SET published_at=? WHERE id=? AND published_at IS NULL
            AND NOT EXISTS (SELECT 1 FROM tb_textbook_unit WHERE edition_id=? AND state<>'READY')
            """).params(LocalDateTime.now(clock), job.editionId(), job.editionId()).update();
    }

    Retry failed(Job job) {
        var next = LocalDateTime.now(clock).plusMinutes(5L * job.attempts() * job.attempts());
        boolean requeue = job.attempts() < MAX_ATTEMPTS;
        int changed = db.sql("""
            UPDATE tb_textbook_unit SET state=?,next_attempt=?,claim_token=NULL,lease_until=NULL
            WHERE id=? AND state='RUNNING' AND claim_token=?
            """).params(requeue ? "QUEUED" : "FAILED", next, job.id(), job.token()).update();
        return new Retry(changed > 0, changed > 0 && requeue ? next : null);
    }

    void release(Job job) {
        db.sql("""
            UPDATE tb_textbook_unit SET state='QUEUED',attempts=attempts-1,next_attempt=?,claim_token=NULL,lease_until=NULL
            WHERE id=? AND state='RUNNING' AND claim_token=?
            """).params(LocalDateTime.now(clock), job.id(), job.token()).update();
    }

    int retryFailed() {
        return db.sql("UPDATE tb_textbook_unit SET state='QUEUED',attempts=0,next_attempt=? WHERE state='FAILED'")
            .param(LocalDateTime.now(clock)).update();
    }

    List<QueueCounts> counts() {
        return db.sql("SELECT state,COUNT(*) AS count FROM tb_textbook_unit GROUP BY state ORDER BY state")
            .query(QueueCounts.class).list();
    }

    private static void validate(EditionInput entry, boolean common) {
        Input.require(entry != null && entry.seriesKey() != null && entry.seriesKey().matches("[a-z0-9-]{1,96}")
                && entry.seriesKey().startsWith("common-") == common && entry.revision() > 0
                && entry.grade() >= 1 && entry.grade() <= 12 && (entry.semester() == 1 || entry.semester() == 2)
                && entry.subject() != null && entry.releasedOn() != null
                && text(entry.course(), 100) && text(entry.publisher(), 100) && text(entry.bookTitle(), 160)
                && text(entry.editionLabel(), 100) && source(entry.sourceUrl()) && entry.topics() != null
                && !entry.topics().isEmpty() && entry.topics().size() <= 30
                && entry.topics().stream().allMatch(topic -> topic != null && text(topic.topic(), 200) && text(topic.scope(), 1000)),
            "교재 계열, 판 번호, 학년·학기, 출처, 단원 범위를 확인해 주세요.");
    }

    private static boolean source(String url) {
        if (!text(url, 500)) return false;
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException error) {
            return false;
        }
    }

    private static boolean text(String value, int max) {
        return value != null && !value.isBlank() && value.length() <= max && value.indexOf('\0') < 0;
    }

    private static void validateContent(LessonContent lesson, StudyCatalog.Subject subject) {
        Input.require(lesson != null && text(lesson.title(), 120) && text(lesson.skill(), 100)
                && lesson.minutes() >= 5 && lesson.minutes() <= 45 && text(lesson.goal(), 400)
                && lesson.paragraphs() != null && lesson.paragraphs().size() >= (subject == StudyCatalog.Subject.READING ? 3 : 2)
                && lesson.paragraphs().size() <= 8 && lesson.paragraphs().stream().allMatch(p -> text(p, 1600))
                && text(lesson.extension(), 800) && lesson.questions() != null && lesson.questions().size() >= 3
                && lesson.questions().size() <= 6 && lesson.questions().stream().allMatch(q -> q != null
                    && text(q.prompt(), 500) && text(q.explanation(), 900) && q.choices() != null
                    && q.choices().size() == 4 && q.choices().stream().allMatch(choice -> text(choice, 240))
                    && q.choices().stream().map(choice -> choice.strip().toLowerCase(Locale.ROOT)).distinct().count() == 4
                    && q.correct() >= 0 && q.correct() < 4),
            "생성된 단원이 학습 콘텐츠 형식을 충족하지 않습니다.");
    }
}
