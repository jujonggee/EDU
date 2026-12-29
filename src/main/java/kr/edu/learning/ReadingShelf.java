package kr.edu.learning;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class ReadingShelf {
    record Book(int grade, String title, String author, String genre, String source, String sourceLabel,
                String focus, List<String> paragraphs, String extension, List<StudyCatalog.Question> questions) {
        public String unitId() { return "shelf-" + grade; }
    }
    private static final String LIBRARY_CATALOG =
        "https://www.nlcy.go.kr/NLCY/contents/C61000000000.do?detailSearch=true&pageNum=1&pageSize=10&isbnOp=isbn&isbnCode=";

    record Recommendation(int grade, String title, String author, String genre, String language, String source) {
        public boolean libraryListing() { return source.startsWith(LIBRARY_CATALOG); }
    }

    private final Map<String, Book> books;
    private final Map<Integer, List<Recommendation>> pool;

    ReadingShelf(ObjectMapper json) throws IOException {
        try (var stream = new ClassPathResource("learning/reading-shelf.json").getInputStream()) {
            List<Book> entries = json.readValue(stream, new TypeReference<>() {});
            if (entries.size() != 12 || entries.stream().anyMatch(book ->
                    book.grade() < 1 || book.grade() > 12 || !book.source().startsWith("https://")
                    || book.paragraphs().size() < 3 || book.questions().isEmpty())) {
                throw new IllegalStateException("Invalid reading shelf");
            }
            books = entries.stream().collect(Collectors.toUnmodifiableMap(Book::unitId, Function.identity()));
        }
        try (var stream = new ClassPathResource("learning/reading-pool.json").getInputStream()) {
            List<Recommendation> entries = json.readValue(stream, new TypeReference<>() {});
            if (entries.stream().anyMatch(item -> item.grade() < 1 || item.grade() > 12
                    || item.title().isBlank() || item.author().isBlank() || item.genre().isBlank()
                    || !List.of("한국어", "영어").contains(item.language())
                    || !validSource(item.source()))) {
                throw new IllegalStateException("Invalid reading recommendation");
            }
            pool = entries.stream().collect(Collectors.groupingBy(Recommendation::grade,
                Collectors.collectingAndThen(Collectors.toList(), List::copyOf)));
            for (int grade = 1; grade <= 12; grade++) {
                var items = recommendations(grade);
                if (items.size() < 30 || items.stream().map(Recommendation::source).distinct().count() != items.size()) {
                    throw new IllegalStateException("Incomplete or duplicated reading recommendations for grade " + grade);
                }
            }
        }
    }

    private static boolean validSource(String source) {
        return source.matches("https://(?:www\\.gutenberg\\.org/ebooks/[0-9]+|ko\\.wikisource\\.org/wiki/[^\\s]+)")
            || (source.startsWith(LIBRARY_CATALOG) && source.substring(LIBRARY_CATALOG.length()).matches("[0-9]{13}"));
    }

    Book grade(int grade) { return books.get("shelf-" + grade); }
    List<Recommendation> recommendations(int grade) { return pool.getOrDefault(grade, List.of()); }

    Book byUnit(String id) { return books.get(id); }

    StudyCatalog.Unit unit(String id) {
        var book = byUnit(id);
        return book == null ? null : new StudyCatalog.Unit(book.unitId(), book.grade(), StudyCatalog.Subject.READING,
            book.title(), book.genre(), 15, book.focus(), book.paragraphs(), book.extension(), book.questions());
    }
}
