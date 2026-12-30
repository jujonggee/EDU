package kr.edu.learning.reading;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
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

    public record Edition(String id, int grade, Integer throughGrade, String title, String genre, String description,
                          String rights, List<Page> pages, String author, URI source) {
        public Edition {
            if (throughGrade == null) throughGrade = grade;
            pages = List.copyOf(pages);
        }

        public boolean includes(int number) { return grade <= number && number <= throughGrade; }
    }

    private final Map<String, Edition> editions;
    private final Map<Integer, List<Edition>> byGrade;

    ReadingLibrary(ObjectMapper json) throws IOException {
        List<Edition> recommendations = readEditions(json, "public-editions.json");
        List<Edition> entries = new ArrayList<>(recommendations);
        entries.addAll(readEditions(json, "recommended-editions.json"));
        entries.addAll(readEditions(json, "editions.json"));
        entries.addAll(collection("elementary-early", 1, 3));
        entries.addAll(collection("elementary-upper", 4, 6));
        entries.addAll(collection("middle", 7, 9));
        entries.addAll(collection("high", 10, 12));
        if (entries.stream().anyMatch(edition -> !edition.id().matches("[a-z0-9-]{1,48}")
                || edition.grade() < 1 || edition.throughGrade() > 12 || edition.grade() > edition.throughGrade()
                || edition.title().isBlank() || edition.description().isBlank() || edition.genre().isBlank()
                || edition.rights().isBlank() || edition.pages().isEmpty()
                || edition.pages().stream().anyMatch(page -> page.heading().isBlank() || page.paragraphs().isEmpty()
                    || page.paragraphs().stream().anyMatch(String::isBlank)))) {
            throw new IllegalStateException("Invalid reading edition");
        }
        if (recommendations.stream().anyMatch(edition -> edition.author() == null || edition.author().isBlank()
                || edition.source() == null || !"https".equals(edition.source().getScheme())
                || !"ko.wikisource.org".equals(edition.source().getHost()))) {
            throw new IllegalStateException("Missing public edition attribution");
        }
        editions = entries.stream().collect(Collectors.toUnmodifiableMap(Edition::id, Function.identity()));
        byGrade = IntStream.rangeClosed(1, 12).boxed().collect(Collectors.toUnmodifiableMap(Function.identity(),
            grade -> recommendations.stream().filter(edition -> edition.includes(grade)).toList()));
        if (byGrade.values().stream().anyMatch(List::isEmpty)) {
            throw new IllegalStateException("Missing recommended reading editions");
        }
    }

    private static List<Edition> readEditions(ObjectMapper json, String name) throws IOException {
        try (var stream = new ClassPathResource("learning/reading/" + name).getInputStream()) {
            return json.readValue(stream, new TypeReference<List<Edition>>() {});
        }
    }

    private static List<Edition> collection(String name, int grade, int throughGrade) throws IOException {
        var resource = new ClassPathResource("learning/reading/collections/" + name + ".tsv");
        String text = resource.getContentAsString(StandardCharsets.UTF_8);
        return text.lines().filter(line -> !line.isBlank() && !line.startsWith("#")).map(line -> {
            var fields = line.split("\t", -1);
            if (fields.length < 10 || fields.length % 2 != 0) {
                throw new IllegalStateException("Invalid page columns in " + name + " for " + fields[0]);
            }
            List<Page> pages = new ArrayList<>();
            for (int index = 4; index < fields.length; index += 2) {
                pages.add(new Page(fields[index], List.of(fields[index + 1].split(" ☆ ", -1))));
            }
            return new Edition(fields[0], grade, throughGrade, fields[1], fields[2], fields[3], "edu 창작 읽기 자료 전문", pages, null, null);
        }).toList();
    }

    public List<Edition> grade(int grade) { return byGrade.getOrDefault(grade, List.of()); }

    public Edition edition(String id) {
        var edition = editions.get(id);
        if (edition == null) throw Input.missing();
        return edition;
    }
}
