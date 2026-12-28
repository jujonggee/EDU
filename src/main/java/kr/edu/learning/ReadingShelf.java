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

    private final Map<String, Book> books;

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
    }

    Book grade(int grade) { return books.get("shelf-" + grade); }

    Book byUnit(String id) { return books.get(id); }

    StudyCatalog.Unit unit(String id) {
        var book = byUnit(id);
        return book == null ? null : new StudyCatalog.Unit(book.unitId(), book.grade(), StudyCatalog.Subject.READING,
            book.title(), book.genre(), 15, book.focus(), book.paragraphs(), book.extension(), book.questions());
    }
}
