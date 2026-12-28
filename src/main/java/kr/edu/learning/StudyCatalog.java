package kr.edu.learning;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import kr.edu.common.Input;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class StudyCatalog {
    enum Subject {
        READING("독서"), MATH("수학"), KOREAN("국어"), ENGLISH("영어"), SCIENCE("과학"), SOCIAL("사회"),
        ETHICS("도덕·윤리"), HISTORY("역사·한국사"), INTEGRATED("통합교과"), TECHNOLOGY("실과·기술·가정"),
        COMPUTING("정보"), PHYSICAL("체육"), MUSIC("음악"), ART("미술"), FOREIGN("제2외국어"),
        CLASSICS("한문"), LIBERAL("교양"), CAREER("진로·창체"), VOCATIONAL("전문 교과");

        private final String label;
        Subject(String label) { this.label = label; }
        public String label() { return label; }
    }

    record Grade(int number, String label) {}
    record School(String label, List<Grade> grades) {}
    record Question(String prompt, List<String> choices, int correct, String explanation) {}
    record Unit(String id, int grade, Subject subject, String title, String skill, int minutes,
                String goal, List<String> paragraphs, String extension, List<Question> questions) {}

    private final List<Grade> grades = IntStream.rangeClosed(1, 12).mapToObj(number ->
        new Grade(number, number <= 6 ? "초등 " + number + "학년"
            : number <= 9 ? "중등 " + (number - 6) + "학년" : "고등 " + (number - 9) + "학년")).toList();
    private final List<Unit> units;
    private final Map<String, Unit> byId;
    private final TextbookLibrary textbooks;
    private final StarterLessons starters;
    private final ReadingShelf shelf;

    StudyCatalog(ObjectMapper mapper, TextbookLibrary textbooks, StarterLessons starters, ReadingShelf shelf) throws IOException {
        this.textbooks = textbooks;
        this.starters = starters;
        this.shelf = shelf;
        try (var stream = new ClassPathResource("learning/study-catalog.json").getInputStream()) {
            units = List.copyOf(mapper.readValue(stream, new TypeReference<List<Unit>>() {}));
        }
        if (units.stream().anyMatch(unit -> !unit.id().matches("[a-z0-9-]{1,48}")
                || unit.grade() < 1 || unit.grade() > grades.size() || unit.paragraphs().isEmpty()
                || unit.questions().isEmpty() || unit.questions().size() > 12
                || unit.questions().stream().anyMatch(question -> question.choices().size() != 4
                    || question.correct() < 0 || question.correct() >= question.choices().size()))) {
            throw new IllegalStateException("Invalid study content");
        }
        byId = units.stream().collect(Collectors.toUnmodifiableMap(Unit::id, unit -> unit));
    }

    List<School> schools() {
        return List.of(new School("초등학교", grades.subList(0, 6)),
            new School("중학교", grades.subList(6, 9)), new School("고등학교", grades.subList(9, 12)));
    }

    Grade grade(int number) {
        Input.require(number >= 1 && number <= grades.size(), "학년을 확인해 주세요.");
        return grades.get(number - 1);
    }

    Unit unit(String id) {
        Unit unit = byId.get(id);
        if (unit != null) return unit;
        var starter = starters.unit(id);
        if (starter != null) return starter;
        var reading = shelf.unit(id);
        return reading != null ? reading : textbooks.generatedUnit(id);
    }

    List<Unit> units(int grade) {
        return units.stream().filter(unit -> unit.grade() == grade)
            .sorted(Comparator.comparing(Unit::subject)).toList();
    }
}
