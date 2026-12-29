package kr.edu.learning.reading;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import kr.edu.common.Input;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
public class ReadingLibrary {
    public record Page(String heading, List<String> paragraphs) {
        public Page { paragraphs = List.copyOf(paragraphs); }
    }

    public record Edition(String id, int grade, String title, String genre, String description,
                          String rights, List<Page> pages) {
        public Edition { pages = List.copyOf(pages); }
    }

    private final Map<String, Edition> editions;
    private final Map<Integer, List<Edition>> byGrade;

    ReadingLibrary(ObjectMapper json) throws IOException {
        try (var stream = new ClassPathResource("learning/reading/editions.json").getInputStream()) {
            List<Edition> entries = json.readValue(stream, new TypeReference<>() {});
            if (entries.stream().anyMatch(edition -> !edition.id().matches("[a-z0-9-]{1,48}")
                    || edition.grade() < 1 || edition.grade() > 12 || edition.title().isBlank()
                    || edition.description().isBlank() || edition.genre().isBlank() || edition.rights().isBlank()
                    || edition.pages().size() < 2 || edition.pages().stream().anyMatch(page -> page.heading().isBlank()
                        || page.paragraphs().isEmpty() || page.paragraphs().stream().anyMatch(String::isBlank)))) {
                throw new IllegalStateException("Invalid reading edition");
            }
            editions = entries.stream().collect(Collectors.toUnmodifiableMap(Edition::id, Function.identity()));
            byGrade = entries.stream().collect(Collectors.groupingBy(Edition::grade,
                Collectors.collectingAndThen(Collectors.toList(), List::copyOf)));
            if (!IntStream.rangeClosed(1, 12).allMatch(byGrade::containsKey)) {
                throw new IllegalStateException("Missing grade in reading editions");
            }
        }
    }

    public List<Edition> grade(int grade) { return byGrade.getOrDefault(grade, List.of()); }

    public Edition edition(String id) {
        var edition = editions.get(id);
        if (edition == null) throw Input.missing();
        return edition;
    }
}
