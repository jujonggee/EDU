package kr.edu.learning;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class StarterLessons {
    private final Map<String, StudyCatalog.Unit> units;
    private final Map<String, String> series;

    StarterLessons() throws IOException {
        var activities = new HashMap<String, Activity[]>();
        for (String row : lines("starter-activities.tsv")) {
            String[] cells = row.split("\t", -1);
            if (cells.length != 3 || activities.put(cells[0], new Activity[] {
                Activity.parse(cells[1]), Activity.parse(cells[2])
            }) != null) throw new IllegalStateException("Invalid starter activity: " + cells[0]);
        }
        var available = new HashMap<String, StudyCatalog.Unit>();
        var links = new HashMap<String, String>();
        for (String row : lines("curriculum-plan.tsv")) {
            var cells = row.split("\t", -1);
            var subject = StudyCatalog.Subject.valueOf(cells[2]);
            for (String grade : cells[1].split(",")) {
                for (int term = 1; term <= 2; term++) {
                    String key = "common-" + cells[0] + "-" + grade + "-" + term;
                    if (subject == StudyCatalog.Subject.READING) {
                        links.put(key, "reading-" + grade + "-" + term);
                        continue;
                    }
                    var pair = activities.get(cells[0]);
                    if (pair == null) throw new IllegalStateException("Starter activity missing: " + cells[0]);
                    String id = "start-" + cells[0] + "-" + grade + "-" + term;
                    var topics = cells[3 + term].split(";");
                    var lesson = pair[term - 1].unit(id, Integer.parseInt(grade), subject, topics[0]);
                    available.put(id, lesson);
                    links.put(key, id);
                }
            }
        }
        for (String row : lines("publisher-activities.tsv")) {
            var cells = row.split("\t", -1);
            if (cells.length != 5 || links.containsKey(cells[0])) throw new IllegalStateException("Invalid publisher activity");
            String id = "start-" + cells[0];
            var activity = Activity.parse(cells[4]);
            available.put(id, activity.unit(id, Integer.parseInt(cells[1]), StudyCatalog.Subject.valueOf(cells[2]), cells[3]));
            links.put(cells[0], id);
        }
        units = Map.copyOf(available);
        series = Map.copyOf(links);
    }

    String forEdition(TextbookLibrary.Edition edition) {
        return edition.revision() == 1 ? series.get(edition.seriesKey()) : null;
    }

    StudyCatalog.Unit unit(String id) { return units.get(id); }

    private static List<String> lines(String resource) throws IOException {
        try (var stream = new ClassPathResource("learning/" + resource).getInputStream()) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8).lines()
                .filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
        }
    }

    private record Activity(String concept, String example, String prompt, List<String> choices, String extension) {
        static Activity parse(String raw) {
            String[] cells = raw.split("~", -1);
            if (cells.length != 8 || java.util.Arrays.stream(cells).anyMatch(String::isBlank)
                    || List.of(cells[3], cells[4], cells[5], cells[6]).stream().distinct().count() != 4) {
                throw new IllegalStateException("Invalid starter lesson: " + raw);
            }
            return new Activity(cells[0], cells[1], cells[2], List.of(cells[3], cells[4], cells[5], cells[6]), cells[7]);
        }

        StudyCatalog.Unit unit(String id, int grade, StudyCatalog.Subject subject, String title) {
            var ordered = new ArrayList<>(choices);
            int correct = Math.floorMod(id.hashCode(), ordered.size());
            java.util.Collections.rotate(ordered, correct);
            return new StudyCatalog.Unit(id, grade, subject, title, "개념과 적용", 9, title,
                List.of(concept, example), extension,
                List.of(new StudyCatalog.Question(prompt, ordered, correct, "핵심 개념과 예시를 다시 확인해 보세요. " + example)));
        }
    }
}
