package kr.edu.learning;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import kr.edu.common.Input;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
class TextbookAutomation {
    private static final Logger LOG = LoggerFactory.getLogger(TextbookAutomation.class);
    private static final String NCIC = "https://ncic.re.kr/bbs/ncicnotice/view/845.do";
    private static final int FEED_LIMIT = 1_000_000;
    private static final Path DEFAULT_FEED = Path.of("data/textbook-feed.json");
    private static final DateTimeFormatter RETRY_TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private final TextbookLibrary library;
    private final TextbookAi ai;
    private final ObjectMapper json;
    private final String feed;
    private volatile String feedStatus;
    private volatile boolean aiAvailable;
    private volatile GenerationTimeout lastTimeout;

    TextbookAutomation(TextbookLibrary library, TextbookAi ai, ObjectMapper json,
                       @Value("${edu.textbook.feed}") String feed) {
        this.library = library;
        this.ai = ai;
        this.json = json;
        this.feed = feed.strip();
        feedStatus = this.feed.isEmpty() && !Files.isRegularFile(DEFAULT_FEED)
            ? "내장 판본 목록 사용 중" : "판본 목록 파일 확인 대기";
    }

    String feedStatus() { return feedStatus; }
    String timeoutStatus() {
        var timeout = lastTimeout;
        return timeout == null ? null : timeout.message();
    }
    String aiStatus() {
        if (!ai.configured()) return "로컬 AI 설치 필요 · 기본 학습 자료는 이용할 수 있습니다.";
        return aiAvailable ? "로컬 AI 연결됨 · 대기 단원 자동 생성 중" : "로컬 모델 실행 확인 중";
    }

    @EventListener(ApplicationReadyEvent.class)
    void seed() throws IOException {
        try (var stream = new ClassPathResource("learning/curriculum-plan.tsv").getInputStream()) {
            var rows = new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines();
            List<TextbookLibrary.EditionInput> editions = new ArrayList<>();
            rows.filter(row -> !row.isBlank() && !row.startsWith("#")).forEach(row -> {
                var columns = row.split("\t", -1);
                if (columns.length != 6) throw new IllegalStateException("Invalid curriculum plan");
                var subject = StudyCatalog.Subject.valueOf(columns[2]);
                for (String gradeNumber : columns[1].split(",")) {
                    int grade = Integer.parseInt(gradeNumber);
                    for (int semester = 1; semester <= 2; semester++) {
                        var topics = Stream.of(columns[3 + semester].split(";"))
                            .map(topic -> new TextbookLibrary.Topic(topic.strip(),
                                "교과 공통 학습 범위: " + topic.strip() + ". 개념 설명과 적용 예를 포함합니다.")).toList();
                        editions.add(new TextbookLibrary.EditionInput("common-" + columns[0] + "-" + grade + "-" + semester,
                            1, grade, semester, subject, columns[3], "교과 공통", columns[3] + " 학습 과정",
                            "edu 공통 학습 1판", NCIC, LocalDate.of(2026, 1, 1), topics));
                    }
                }
            });
            library.register(editions, true);
        }
        for (String resource : List.of("textbook-starter.json", "textbook-expanded.json")) {
            try (var stream = new ClassPathResource("learning/" + resource).getInputStream()) {
                library.register(parse(stream.readNBytes(FEED_LIMIT + 1)), false);
            }
        }
    }

    @Scheduled(initialDelayString = "${edu.textbook.feed-initial-delay:15000}", fixedDelayString = "${edu.textbook.feed-delay:60000}")
    void synchronize() {
        try {
            var path = feed.isEmpty() ? DEFAULT_FEED : Path.of(feed);
            if (feed.isEmpty() && !Files.isRegularFile(path)) {
                feedStatus = "내장 판본 목록 사용 중";
                return;
            }
            try (var stream = Files.newInputStream(path)) {
                var entries = parse(stream.readNBytes(FEED_LIMIT + 1));
                int added = library.register(entries, false);
                feedStatus = "판본 목록 연결됨 · " + entries.size() + "종 확인 · " +
                    (added == 0 ? "새 판본 없음" : "새 판본 " + added + "종 등록");
            }
        } catch (Exception error) {
            feedStatus = "판본 목록 파일을 읽지 못했습니다. 경로와 JSON 형식을 확인해 주세요.";
            LOG.warn("Textbook catalog synchronization failed ({})", error.getClass().getSimpleName());
        }
    }

    @Scheduled(initialDelayString = "${edu.textbook.ai-initial-delay:30000}", fixedDelayString = "${edu.textbook.ai-delay:20000}")
    void generate() {
        if (!ai.configured()) return;
        try {
            aiAvailable = ai.available();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return;
        } catch (IOException error) {
            aiAvailable = false;
        }
        if (!aiAvailable) return;
        var job = library.claim(ai.generationTimeout().plusMinutes(1));
        if (job == null) return;
        try {
            library.complete(job, ai.generate(job));
            var timeout = lastTimeout;
            if (timeout != null && timeout.unitId() == job.id()) lastTimeout = null;
        } catch (InterruptedException error) {
            try {
                library.release(job);
            } catch (DataAccessException failure) {
                LOG.warn("Textbook unit {} will be recovered when its lease expires", job.id());
            } finally {
                Thread.currentThread().interrupt();
            }
        } catch (HttpTimeoutException error) {
            var retry = library.failed(job);
            if (!retry.updated()) return;
            String reason = error instanceof HttpConnectTimeoutException ? "로컬 AI 연결 시간 초과"
                : "로컬 AI 응답 시간 초과 (" + ai.generationTimeout().toSeconds() + "초)";
            var next = retry.nextAttempt();
            String action = next == null ? "자동 재시도 종료. 실패 단원 재시도를 사용할 수 있습니다."
                : "자동 재시도 예정 " + RETRY_TIME.format(next);
            lastTimeout = new GenerationTimeout(job.id(), "단원 #" + job.id() + " · " + reason + " · " + action);
            LOG.warn("Textbook unit {} timed out ({}, response limit {}s, attempt {}, next retry {})",
                job.id(), error.getClass().getSimpleName(), ai.generationTimeout().toSeconds(), job.attempts(), next);
        } catch (Exception error) {
            library.failed(job);
            LOG.warn("Textbook unit {} generation failed ({})", job.id(), error.getClass().getSimpleName());
        }
    }

    List<TextbookLibrary.EditionInput> parse(byte[] body) {
        Input.require(body.length > 0 && body.length <= FEED_LIMIT, "교재 목록은 1MB 이하 JSON 배열이어야 합니다.");
        try {
            return json.readValue(body, new TypeReference<List<TextbookLibrary.EditionInput>>() {});
        } catch (IOException error) {
            throw Input.bad("교재 목록의 JSON 형식 또는 항목 값을 확인해 주세요.");
        }
    }

    private record GenerationTimeout(long unitId, String message) {}
}
