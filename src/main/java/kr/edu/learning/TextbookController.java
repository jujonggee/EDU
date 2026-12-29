package kr.edu.learning;

import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import kr.edu.account.AccountView;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
class TextbookController {
    private final AccountView view;
    private final StudyCatalog catalog;
    private final TextbookLibrary library;
    private final TextbookAutomation automation;
    private final StarterLessons starters;

    TextbookController(AccountView view, StudyCatalog catalog, TextbookLibrary library, TextbookAutomation automation,
                       StarterLessons starters) {
        this.view = view;
        this.catalog = catalog;
        this.library = library;
        this.automation = automation;
        this.starters = starters;
    }

    record Book(TextbookLibrary.Edition active, TextbookLibrary.Edition latest, int versions, String starter) {}

    @GetMapping("/learn/textbooks")
    String browse(@RequestParam(required = false, name = "grade") Integer requestedGrade,
                  @RequestParam(defaultValue = "1") int semester, @RequestParam(required = false) StudyCatalog.Subject subject,
                  @RequestParam(defaultValue = "") String course, @RequestParam(defaultValue = "") String publisher,
                  Principal principal, Model model) {
        var account = view.populate(model, principal);
        int grade = requestedGrade != null ? requestedGrade : Objects.requireNonNullElse(account.defaultGrade(), SchoolGrades.FIRST);
        var selected = SchoolGrades.grade(grade);
        Input.require(semester == 1 || semester == 2, "학기를 선택해 주세요.");
        var allEditions = library.editions(grade, semester);
        var editions = allEditions.stream().filter(edition -> subject == null || edition.category() == subject).toList();
        var series = new LinkedHashMap<String, List<TextbookLibrary.Edition>>();
        for (var edition : editions) {
            if ((course.isEmpty() || edition.course().equals(course))
                    && (publisher.isEmpty() || edition.publisher().equals(publisher))) {
                series.computeIfAbsent(edition.seriesKey(), key -> new ArrayList<>()).add(edition);
            }
        }
        var books = series.values().stream().map(items -> {
            var latest = items.get(0);
            var active = items.stream().filter(TextbookLibrary.Edition::published).findFirst()
                .orElseGet(() -> items.stream().filter(item -> starters.forEdition(item) != null).findFirst().orElse(latest));
            return new Book(active, latest, items.size(), starters.forEdition(active));
        }).toList();
        model.addAttribute("schools", SchoolGrades.schools());
        model.addAttribute("grade", selected);
        model.addAttribute("semester", semester);
        model.addAttribute("courses", editions.stream().map(TextbookLibrary.Edition::course).distinct().toList());
        model.addAttribute("publishers", editions.stream().map(TextbookLibrary.Edition::publisher).distinct().sorted().toList());
        model.addAttribute("selectedCourse", course);
        model.addAttribute("selectedPublisher", publisher);
        model.addAttribute("subjects", allEditions.stream().map(TextbookLibrary.Edition::category).distinct().sorted().toList());
        model.addAttribute("selectedSubject", subject);
        model.addAttribute("books", books);
        return "learning/textbooks";
    }

    @GetMapping("/learn/textbooks/{id}")
    String edition(@PathVariable long id, Principal principal, Model model) {
        view.populate(model, principal);
        var edition = library.edition(id);
        model.addAttribute("selection", library.course(edition));
        model.addAttribute("grade", SchoolGrades.grade(edition.grade()));
        String starterId = starters.forEdition(edition);
        if (starterId != null) model.addAttribute("starterLesson", catalog.unit(starterId));
        model.addAttribute("editions", library.editions(edition.grade(), edition.semester()).stream()
            .filter(item -> item.seriesKey().equals(edition.seriesKey())).toList());
        return "learning/textbook";
    }

    @GetMapping("/admin/curriculum")
    String manage(Principal principal, Model model) {
        view.populate(model, principal);
        model.addAttribute("counts", library.counts());
        model.addAttribute("aiStatus", automation.aiStatus());
        model.addAttribute("aiTimeoutStatus", automation.timeoutStatus());
        model.addAttribute("feedStatus", automation.feedStatus());
        return "learning/textbook-admin";
    }

    @PostMapping("/admin/curriculum/import")
    String importCatalog(@RequestParam String manifest, RedirectAttributes redirect) {
        int added = library.register(automation.parse(manifest.getBytes(StandardCharsets.UTF_8)), false);
        redirect.addFlashAttribute("feedback", "새 판본 " + added + "종을 생성 대기열에 등록했습니다.");
        return "redirect:/admin/curriculum";
    }

    @PostMapping("/admin/curriculum/retry")
    String retry(RedirectAttributes redirect) {
        int queued = library.retryFailed();
        redirect.addFlashAttribute("feedback", "단원 " + queued + "개를 다시 생성하도록 등록했습니다.");
        return "redirect:/admin/curriculum";
    }

    @PostMapping("/admin/curriculum/sync")
    String synchronize(RedirectAttributes redirect) {
        automation.synchronize();
        redirect.addFlashAttribute("feedback", automation.feedStatus());
        return "redirect:/admin/curriculum";
    }
}
