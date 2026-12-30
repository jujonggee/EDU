package kr.edu.learning;

import java.security.Principal;
import java.util.Locale;
import java.util.Objects;
import kr.edu.account.AccountView;
import kr.edu.common.Input;
import kr.edu.common.SchoolGrades;
import kr.edu.learning.reading.ReadingLibrary;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
class ReadingShelfController {
    private final AccountView view;
    private final StudyCatalog catalog;
    private final GuidedStudy study;
    private final ReadingShelf shelf;
    private final ReadingLibrary library;

    ReadingShelfController(AccountView view, StudyCatalog catalog, GuidedStudy study, ReadingShelf shelf,
                           ReadingLibrary library) {
        this.view = view;
        this.catalog = catalog;
        this.study = study;
        this.shelf = shelf;
        this.library = library;
    }

    @GetMapping("/learn/reading")
    String shelf(@RequestParam(required = false, name = "grade") Integer requestedGrade,
                 @RequestParam(defaultValue = "") String language,
                 @RequestParam(defaultValue = "") String q, Principal principal, Model model) {
        var account = view.populate(model, principal);
        int grade = requestedGrade != null ? requestedGrade : Objects.requireNonNullElse(account.defaultGrade(), SchoolGrades.FIRST);
        model.addAttribute("grade", SchoolGrades.grade(grade));
        model.addAttribute("schools", SchoolGrades.schools());
        model.addAttribute("book", shelf.grade(grade));
        model.addAttribute("editions", library.grade(grade));
        String search = Input.bounded(q.strip(), 100);
        String needle = search.toLowerCase(Locale.ROOT);
        var pool = shelf.recommendations(grade);
        model.addAttribute("poolSize", pool.size());
        model.addAttribute("languages", pool.stream().map(ReadingShelf.Recommendation::language).distinct().toList());
        model.addAttribute("selectedLanguage", language);
        model.addAttribute("search", search);
        model.addAttribute("recommendations", pool.stream()
            .filter(item -> language.isEmpty() || item.language().equals(language))
            .filter(item -> (item.title() + " " + item.author() + " " + item.genre()).toLowerCase(Locale.ROOT).contains(needle))
            .toList());
        model.addAttribute("originals", catalog.units(grade).stream()
            .filter(unit -> unit.subject() == StudyCatalog.Subject.READING).toList());
        model.addAttribute("readingProgress", study.progress(account.id()));
        return "learning/reading-shelf";
    }

    @GetMapping("/learn/reading/books/{id}")
    String read(@PathVariable String id, @RequestParam(required = false) Integer page,
                @RequestParam(required = false) Integer grade, Principal principal, Model model) {
        var edition = library.edition(id);
        int selectedGrade = grade == null ? edition.grade() : grade;
        if (!edition.includes(selectedGrade) || (page != null && (page < 1 || page > edition.pages().size()))) {
            throw Input.missing();
        }
        if (page != null) {
            return "redirect:/learn/reading/books/" + edition.id() + "?grade=" + selectedGrade + "#page-" + page;
        }
        view.populate(model, principal);
        model.addAttribute("grade", SchoolGrades.grade(selectedGrade));
        model.addAttribute("edition", edition);
        return "learning/reading/reader";
    }
}
